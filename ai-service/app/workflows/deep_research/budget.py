"""Durable reservations precede paid work. Unknown outcomes keep their reservation."""

from datetime import datetime, timezone

from psycopg.types.json import Jsonb
from psycopg_pool import AsyncConnectionPool


class BudgetExhausted(Exception):
    pass


class Budget:
    def __init__(self, pool: AsyncConnectionPool, run: str, deadline: datetime, limits: dict[str, int]):
        self.pool, self.run, self.deadline, self.limits = pool, run, deadline, limits

    async def open(self):
        async with self.pool.connection() as conn:
            await conn.execute(
                """INSERT INTO sapio_research_budget (run_id, deadline, limits, usage, reservations)
                   VALUES (%s, %s, %s, '{}'::jsonb, '{}'::jsonb) ON CONFLICT DO NOTHING""",
                (self.run, self.deadline, Jsonb(self.limits)),
            )
            cursor = await conn.execute("SELECT deadline FROM sapio_research_budget WHERE run_id = %s", (self.run,))
            self.deadline = min(self.deadline, (await cursor.fetchone())[0])

    async def reserve(self, key: str, **amounts: int):
        async with self.pool.connection() as conn, conn.transaction():
            cursor = await conn.execute(
                "SELECT deadline, limits, usage, reservations FROM sapio_research_budget WHERE run_id = %s FOR UPDATE",
                (self.run,),
            )
            deadline, limits, usage, reservations = await cursor.fetchone()
            if key in reservations or datetime.now(timezone.utc) >= min(deadline, self.deadline):
                raise BudgetExhausted
            for name, amount in amounts.items():
                if usage.get(name, 0) + amount > min(limits[name], self.limits[name]):
                    raise BudgetExhausted
            for name, amount in amounts.items():
                usage[name] = usage.get(name, 0) + amount
            reservations[key] = amounts
            await conn.execute("UPDATE sapio_research_budget SET usage=%s, reservations=%s WHERE run_id=%s",
                               (Jsonb(usage), Jsonb(reservations), self.run))

    async def reconcile_tokens(self, key: str, input_tokens: int | None, output_tokens: int | None):
        async with self.pool.connection() as conn, conn.transaction():
            cursor = await conn.execute(
                "SELECT usage, reservations FROM sapio_research_budget WHERE run_id=%s FOR UPDATE", (self.run,))
            usage, reservations = await cursor.fetchone()
            entry = reservations[key]
            if entry.get("reconciled"):
                return
            for name, value in (("input_tokens", input_tokens), ("output_tokens", output_tokens)):
                if type(value) is int and value > 0:
                    usage[name] += value - entry[name]
            entry["reconciled"] = True
            await conn.execute("UPDATE sapio_research_budget SET usage=%s, reservations=%s WHERE run_id=%s",
                               (Jsonb(usage), Jsonb(reservations), self.run))

    async def snapshot(self) -> dict[str, int]:
        async with self.pool.connection() as conn:
            cursor = await conn.execute("SELECT usage FROM sapio_research_budget WHERE run_id=%s", (self.run,))
            return (await cursor.fetchone())[0]
