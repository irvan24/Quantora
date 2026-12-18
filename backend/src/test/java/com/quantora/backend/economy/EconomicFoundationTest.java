package com.quantora.backend.economy;

import com.quantora.backend.economy.EconomicDataService.Availability;
import com.quantora.backend.economy.EconomicSeries.Point;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EconomicFoundationTest {
    private static final String CPI = "usa:headline_inflation";
    private static final LocalDate JAN = LocalDate.of(2025, 1, 1);
    private static final LocalDate MAR = JAN.plusMonths(2);
    private static final Instant RETRIEVED = Instant.parse("2025-04-03T00:00:00Z");
    private static final String HEADER =
            "STRUCTURE,STRUCTURE_ID,ACTION,REF_AREA,FREQ,MEASURE,UNIT_MEASURE,ACTIVITY,ADJUSTMENT,TRANSFORMATION,"
                    + "TIME_PERIOD,OBS_VALUE,OBS_STATUS,UNIT_MULT,Description\n";
    private static final String PREFIX = "DATAFLOW,\"OECD.SDD.STES:DSD_KEI@DF_KEI(4.0)\",I,USA,M,CP,GR,_Z,_Z,GY,";

    @Test
    void parsesQuotedSdmxValidatesVersionAndPreservesMissingPeriodsAndZero() throws IOException {
        var series = new EconomicSeries(CPI, "USA", "headline_inflation", "Headline inflation", "", "",
                "MONTHLY", "PERCENT_CHANGE", "", "", "OECD", "OECD.SDD.STES,DSD_KEI@DF_KEI", "4.0",
                "USA.M.CP.GR._Z._Z.GY", "", true, "", "", 1, false, java.util.Set.of(), EconomicSeries.KEI_DIMENSIONS);
        var csv = HEADER + PREFIX + "2025-01,0,A,0,\"sample, \"\"quoted\"\"\"\n"
                + PREFIX + "2025-03,,M,0,\"multiline\nlabel\"";
        var points = SdmxCsv.parse(csv, series, JAN, MAR, RETRIEVED);
        assertThat(points).extracting(Point::period).containsExactly(JAN, MAR);
        assertThat(points.getFirst().value()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(points.getLast().value()).isNull();
        assertThat(points.getLast().publishedOn()).isNull();
        for (String invalid : List.of(csv.replace("(4.0)", "(4.1)"), csv.replace(",USA,", ",FRA,"),
                csv.replace(",M,CP,", ",Q,CP,"), csv.replace(",GR,", ",IX,"), csv.replace(",GY,", ",G1,"),
                csv.replace("0,A,0", "0,A,3"), csv.replace(",,M,", ",,A,"),
                csv.replace("2025-03", "2025-01"))) {
            assertThatThrownBy(() -> SdmxCsv.parse(invalid, series, JAN, MAR, RETRIEVED)).isInstanceOf(IOException.class);
        }
        assertThat(OecdEconomicDataProvider.retryNotBefore("7200", RETRIEVED))
                .isEqualTo(RETRIEVED.plusSeconds(7200));
        assertThat(OecdEconomicDataProvider.retryNotBefore("0", RETRIEVED))
                .isEqualTo(RETRIEVED.plusSeconds(3600));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ECONOMY_TEST_DB_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/economy_fixture")
    void migratesAndVerifiesRightsSyncRevisionsAndReadContracts() throws Exception {
        var dataSource = new DriverManagerDataSource(System.getenv("ECONOMY_TEST_DB_URL"),
                System.getenv("ECONOMY_TEST_DB_USER"), "");
        Flyway.configure().dataSource(dataSource).load().migrate();
        var db = new JdbcTemplate(dataSource);
        assertThat(db.queryForObject("SELECT count(*) FROM economic_series", Integer.class)).isEqualTo(9);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM economic_series_right
                WHERE decision='ALLOWED_WITH_CONDITIONS' AND conditions_confirmed
                """, Integer.class)).isEqualTo(45);
        assertThat(db.queryForObject("""
                SELECT count(*) FROM economic_series_right
                WHERE usage IN ('AI_INFERENCE','AI_ANSWER_RETENTION') AND decision='UNVERIFIED'
                """, Integer.class)).isEqualTo(18);
        var fiscal = new EconomicDataRepository(db).series().stream()
                .filter(s -> s.indicatorId().equals("government_fiscal_balance_gdp")).findFirst().orElseThrow();
        var providerUrl = new OecdEconomicDataProvider(URI.create("https://sdmx.oecd.org/public/rest/v1"),
                Duration.ofSeconds(2), Duration.ofSeconds(5)).request(fiscal, JAN, MAR);
        assertThat(providerUrl.getQuery()).contains("startPeriod=2025&endPeriod=2025");
        var annualCsv = """
                STRUCTURE,STRUCTURE_ID,ACTION,FREQ,REF_AREA,MEASURE,UNIT_MEASURE,SECTOR,EDITION,CATEGORY,TIME_PERIOD,OBS_VALUE,OBS_STATUS,UNIT_MULT,CONF_STATUS
                DATAFLOW,OECD.GOV.GIP:DSD_GOV@DF_GOV_PF_YU(1.0),I,A,USA,GNLB,PT_B1GQ,S13,YU,PF,2025,-1.23,P,0,F
                """;
        var annual = SdmxCsv.parse(annualCsv, fiscal, JAN, MAR, RETRIEVED);
        assertThat(annual).extracting(Point::period).containsExactly(JAN);
        assertThat(annual.getFirst().status()).isEqualTo("P");
        assertThatThrownBy(() -> SdmxCsv.parse(annualCsv.replace(",0,F", ",0,C"), fiscal, JAN, MAR, RETRIEVED))
                .isInstanceOf(IOException.class).hasMessageContaining("Non-public");
        // Keep the synthetic synchronization scenario independent of real-world permissions.
        db.update("UPDATE economic_series SET approved_feed_evidence=NULL");
        db.update("UPDATE economic_series_right SET decision='UNVERIFIED', conditions_confirmed=false");

        var repository = new EconomicDataRepository(db);
        var service = new EconomicDataService(repository, false, Duration.ofDays(3));
        var mockMvc = MockMvcBuilders.standaloneSetup(new EconomicDataController(service)).build();
        var fail = new AtomicBoolean();
        var called = new java.util.concurrent.atomic.AtomicInteger();
        var changed = new AtomicBoolean();
        EconomicDataProvider provider = new EconomicDataProvider() {
            @Override
            public URI request(EconomicSeries series, LocalDate from, LocalDate to) {
                return URI.create("https://example.invalid/synthetic");
            }

            @Override
            public List<Point> fetch(EconomicSeries series, LocalDate from, LocalDate to) throws IOException {
                called.incrementAndGet();
                if (fail.get()) throw new Failure("HTTP_429", Instant.now().plusSeconds(3600));
                var value = changed.get() ? new BigDecimal("2.001") : new BigDecimal("1.234567890123456");
                return List.of(new Point(JAN, value, "A", RETRIEVED, null),
                        new Point(MAR, null, "M", RETRIEVED, null));
            }
        };
        var sync = new EconomicDataSync(repository, provider, new DataSourceTransactionManager(dataSource), true, false, 5, 24);
        sync.synchronize();
        assertThat(called.get()).isZero();

        db.update("UPDATE economic_series SET approved_feed_evidence='synthetic only' WHERE id=?", CPI);
        db.update("""
                UPDATE economic_series_right SET decision='ALLOWED_WITH_CONDITIONS',
                      evidence='synthetic only', verified_on=CURRENT_DATE, conditions='test database only'
                WHERE series_id=? AND usage IN ('DEVELOPMENT_RETRIEVAL','STORAGE','PUBLIC_DISPLAY')
                """, CPI);
        sync.synchronize();
        assertThat(called.get()).isZero();
        db.update("UPDATE economic_series_right SET conditions_confirmed=true WHERE series_id=? AND decision='ALLOWED_WITH_CONDITIONS'", CPI);
        sync.synchronize();
        sync.synchronize();
        assertThat(called.get()).isOne();

        mockMvc.perform(get("/api/economy/countries/USA/indicators/headline_inflation/observations")
                        .param("from", "2025-01-01").param("to", "2025-03-31"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availability").value("AVAILABLE"))
                .andExpect(jsonPath("$.observations.length()").value(2))
                .andExpect(jsonPath("$.observations[0].periodStart").value("2025-01-01"))
                .andExpect(jsonPath("$.observations[1].availability").value("MISSING"));
        mockMvc.perform(get("/api/economy/countries/FRA/overview"))
                .andExpect(jsonPath("$.availability").value("UNSUPPORTED"));
        mockMvc.perform(get("/api/economy/countries/usa/indicators/headline_inflation/observations")
                        .param("from", "2025-04-01").param("to", "2025-03-31"))
                .andExpect(status().isBadRequest());
        assertThat(new EconomicDataService(repository, true, Duration.ofDays(3))
                .history("USA", "headline_inflation", JAN, MAR).observations()).isEmpty();

        db.update("UPDATE economic_sync_run SET attempted_at=now()-interval '2 hours'");
        sync.synchronize();
        assertThat(db.queryForObject("SELECT count(*) FROM economic_observation_revision", Integer.class)).isZero();
        changed.set(true);
        db.update("UPDATE economic_sync_run SET attempted_at=now()-interval '2 hours'");
        sync.synchronize();
        assertThat(db.queryForObject("SELECT previous_value FROM economic_observation_revision", BigDecimal.class))
                .isEqualByComparingTo("1.234567890123456");

        fail.set(true);
        db.update("UPDATE economic_sync_run SET attempted_at=now()-interval '2 hours'");
        sync.synchronize();
        var history = service.history("USA", "headline_inflation", JAN, MAR);
        assertThat(history.availability()).isEqualTo(Availability.STALE);
        assertThat(history.observations().getFirst().value()).isEqualByComparingTo("2.001");
        assertThat(history.observations().getFirst().locallyRevised()).isTrue();
        int attempts = called.get();
        db.update("UPDATE economic_sync_run SET attempted_at=now()-interval '2 hours'");
        sync.synchronize();
        assertThat(called.get()).isEqualTo(attempts);

        db.update("UPDATE economic_series_right SET decision='UNVERIFIED' WHERE series_id=? AND usage='PUBLIC_DISPLAY'", CPI);
        history = service.history("USA", "headline_inflation", JAN, MAR);
        assertThat(history.availability()).isEqualTo(Availability.NOT_LICENSED);
        assertThat(history.observations()).isEmpty();
    }
}
