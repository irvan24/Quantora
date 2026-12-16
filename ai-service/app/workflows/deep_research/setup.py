"""Bootstrap or prune the isolated PostgreSQL checkpointer schema."""

import argparse
import asyncio
import os

from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver


async def main(retain_hours: int | None):
    async with AsyncPostgresSaver.from_conn_string(os.environ["SAPIO_DEEP_RESEARCH_SETUP_DSN"]) as saver:
        cursor = await saver.conn.execute("SELECT current_schema() AS name")
        if (await cursor.fetchone())["name"] != "sapio_checkpoints":
            raise SystemExit("Set the setup connection search_path to sapio_checkpoints.")
        if retain_hours is not None:
            rows = await saver.conn.execute("""
                SELECT run_id FROM sapio_research_budget
                 WHERE deadline < now() - make_interval(hours => %s) ORDER BY deadline LIMIT 100
                """, (retain_hours,))
            for item in await rows.fetchall():
                run = item["run_id"]
                # Expired runs cannot resume. Deletion is safe to retry if interrupted between tables.
                await saver.adelete_thread(run)
                await saver.conn.execute("DELETE FROM sapio_research_budget WHERE run_id = %s", (run,))
            return
        await saver.setup()
        await saver.conn.execute("""
            CREATE TABLE IF NOT EXISTS sapio_research_budget (
                run_id TEXT PRIMARY KEY,
                deadline TIMESTAMPTZ NOT NULL,
                limits JSONB NOT NULL,
                usage JSONB NOT NULL,
                reservations JSONB NOT NULL
            )
        """)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prune-expired-hours", type=int, help="Delete checkpoint data for up to 100 expired runs")
    args = parser.parse_args()
    if args.prune_expired_hours is not None and args.prune_expired_hours < 1:
        parser.error("The retention interval must be at least one hour.")
    asyncio.run(main(args.prune_expired_hours))
