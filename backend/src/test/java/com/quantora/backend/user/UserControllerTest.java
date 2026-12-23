package com.quantora.backend.user;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.onboarding.repository.OnboardingProfileRepository;
import com.quantora.backend.portfolio.repository.PortfolioHoldingRepository;
import com.quantora.backend.reflect.repository.InvestmentThesisRepository;
import com.quantora.backend.reflect.repository.JournalEntryRepository;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import com.quantora.backend.research.repository.CompanyVisitRepository;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.usage.GenerationSlotRepository;
import com.quantora.backend.usage.UsageCounterRepository;
import com.quantora.backend.usage.UsageLedgerRepository;
import com.quantora.backend.usage.UsageQuotaService;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import com.quantora.backend.watchlist.repository.WatchlistItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerTest extends ApiTestSupport {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PortfolioHoldingRepository holdingRepository;

    @Autowired
    private WatchlistItemRepository watchlistItemRepository;

    @Autowired
    private CompanyVisitRepository companyVisitRepository;

    @Autowired
    private InvestmentThesisRepository thesisRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private OnboardingProfileRepository onboardingProfileRepository;

    @Autowired
    private ThesisDraftRepository thesisDraftRepository;

    @Autowired
    private UsageQuotaService quotas;

    @Autowired
    private UsageLedgerRepository usageLedger;

    @Autowired
    private UsageCounterRepository usageCounters;

    @Autowired
    private GenerationSlotRepository generationSlots;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void updateProfileRequiresAuthentication() throws Exception {
        mockMvc.perform(put("/api/users/me").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateProfileChangesTheNameReturnedByMe() throws Exception {
        Session session = register(uniqueEmail("profile-update"));

        mockMvc.perform(jsonPut("/api/users/me", Map.of("firstName", "Ada", "lastName", "Lovelace"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Ada"))
                .andExpect(jsonPath("$.lastName").value("Lovelace"));

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Ada"));
    }

    @Test
    void updateProfileRejectsBlankNames() throws Exception {
        Session session = register(uniqueEmail("profile-invalid"));

        mockMvc.perform(jsonPut("/api/users/me", Map.of("firstName", "", "lastName", "Lovelace"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changePasswordSucceedsAndRevokesExistingSessions() throws Exception {
        Session session = register(uniqueEmail("password-change"));

        mockMvc.perform(jsonPut("/api/users/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "NewPass1!"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(jsonPost("/api/auth/refresh", Map.of("refreshToken", session.refreshToken())))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", session.email(), "password", "NewPass1!")))
                .andExpect(status().isOk());
    }

    @Test
    void changePasswordRejectsTheWrongCurrentPassword() throws Exception {
        Session session = register(uniqueEmail("password-wrong"));

        mockMvc.perform(jsonPut("/api/users/me/password", Map.of("currentPassword", "WrongPass1!", "newPassword", "NewPass1!"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteAccountRequiresThePassword() throws Exception {
        Session session = register(uniqueEmail("delete-wrong"));

        mockMvc.perform(deleteWithBody("/api/users/me", Map.of("password", "WrongPass1!"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteAccountSoftDeletesAndLogsOutEverywhere() throws Exception {
        Session session = register(uniqueEmail("delete-ok"));

        mockMvc.perform(deleteWithBody("/api/users/me", Map.of("password", PASSWORD))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", session.email(), "password", PASSWORD)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteAccountRemovesEverythingTheUserSavedButNothingElse() throws Exception {
        Session leaving = register(uniqueEmail("delete-data"));
        Session staying = register(uniqueEmail("delete-data-other"));
        saveEverything(leaving);
        saveEverything(staying);
        Long leavingId = userId(leaving);
        Long stayingId = userId(staying);
        jdbc.sql("""
                INSERT INTO learn_progress (user_id, lesson_id, position, completed)
                VALUES (:userId, 'intro', 10, FALSE)
                """).param("userId", leavingId).update();
        jdbc.sql("""
                INSERT INTO learn_quiz_attempt (user_id, attempt_id, lesson_id, score, question_count)
                VALUES (:userId, :attempt, 'intro', 1, 1)
                """).param("userId", leavingId).param("attempt", java.util.UUID.randomUUID()).update();
        jdbc.sql("""
                INSERT INTO learn_progress (user_id, lesson_id, position, completed)
                VALUES (:userId, 'intro', 20, FALSE)
                """).param("userId", stayingId).update();
        quotas.consumeChat(leavingId, "delete-usage");
        quotas.consumeChat(stayingId, "keep-usage");
        quotas.acquireSlot(leavingId, "chat:delete-usage", java.time.Instant.now().plusSeconds(60));
        quotas.acquireSlot(stayingId, "chat:keep-usage", java.time.Instant.now().plusSeconds(60));

        mockMvc.perform(deleteWithBody("/api/users/me", Map.of("password", PASSWORD))
                        .with(bearer(leaving.accessToken())))
                .andExpect(status().isNoContent());

        assertThat(holdingRepository.findAllByUserIdOrderByCreatedAtAsc(leavingId)).isEmpty();
        assertThat(watchlistItemRepository.findAllByUserIdOrderByCreatedAtDesc(leavingId)).isEmpty();
        assertThat(companyVisitRepository.findAllByUserIdOrderByLastViewedAtDesc(leavingId)).isEmpty();
        assertThat(thesisRepository.findAllByUserIdOrderByCreatedAtDesc(leavingId)).isEmpty();
        assertThat(journalEntryRepository.findAllByUserIdOrderByCreatedAtDesc(leavingId)).isEmpty();
        assertThat(onboardingProfileRepository.findByUserId(leavingId)).isEmpty();
        assertThat(thesisDraftRepository.findByUserIdAndSymbol(leavingId, "MSFT")).isEmpty();
        User deleted = userRepository.findById(leavingId).orElseThrow();
        assertThat(deleted.getDeletedAt()).isNotNull();
        assertThat(deleted.getEmail()).isEqualTo("deleted-" + leavingId + "@invalid.quantora");
        assertThat(deleted.getFirstName()).isNull();
        assertThat(deleted.getLastName()).isNull();
        assertThat(deleted.getPassword()).isNotBlank();
        assertThat(userRepository.findByEmailIgnoreCase(leaving.email())).isEmpty();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM learn_progress WHERE user_id = :userId")
                .param("userId", leavingId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM learn_quiz_attempt WHERE user_id = :userId")
                .param("userId", leavingId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM refresh_tokens WHERE user_id = :userId")
                .param("userId", leavingId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = :userId")
                .param("userId", leavingId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM email_verification_tokens WHERE user_id = :userId")
                .param("userId", leavingId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM learn_progress WHERE user_id = :userId")
                .param("userId", stayingId).query(Integer.class).single()).isEqualTo(1);
        mockMvc.perform(jsonPost("/api/auth/register", registerPayload(leaving.email(), PASSWORD)))
                .andExpect(status().isCreated());
        assertThat(usageLedger.findAll()).noneMatch(entry -> leavingId.equals(entry.getUserId()));
        assertThat(usageLedger.findAll()).anyMatch(entry -> stayingId.equals(entry.getUserId()));
        assertThat(usageCounters.findAll()).noneMatch(counter -> leavingId.equals(counter.getUserId()));
        assertThat(usageCounters.findAll()).anyMatch(counter -> stayingId.equals(counter.getUserId()));
        assertThat(generationSlots.findById(leavingId)).isEmpty();
        assertThat(generationSlots.findById(stayingId)).isPresent();

        assertThat(holdingRepository.findAllByUserIdOrderByCreatedAtAsc(stayingId)).hasSize(1);
        assertThat(watchlistItemRepository.findAllByUserIdOrderByCreatedAtDesc(stayingId)).hasSize(1);
        assertThat(companyVisitRepository.findAllByUserIdOrderByLastViewedAtDesc(stayingId)).hasSize(1);
        assertThat(thesisRepository.findAllByUserIdOrderByCreatedAtDesc(stayingId)).hasSize(1);
        assertThat(journalEntryRepository.findAllByUserIdOrderByCreatedAtDesc(stayingId)).hasSize(1);
        assertThat(onboardingProfileRepository.findByUserId(stayingId)).isPresent();
        assertThat(thesisDraftRepository.findByUserIdAndSymbol(stayingId, "MSFT")).isPresent();
        assertThat(companyVisitRepository.findByUserIdAndSymbol(stayingId, "AAPL")).get()
                .extracting(visit -> visit.getReviewedAreas().size()).isEqualTo(1);
    }

    private void saveEverything(Session session) throws Exception {
        String token = session.accessToken();
        mockMvc.perform(jsonPut("/api/onboarding", onboardingPlan()).with(bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(jsonPost("/api/portfolio/holdings", Map.of("symbol", "AAPL", "shares", "2", "averagePrice", "100")).with(bearer(token)))
                .andExpect(status().isCreated());
        mockMvc.perform(jsonPost("/api/watchlist", Map.of("symbol", "AAPL")).with(bearer(token)))
                .andExpect(status().isCreated());
        mockMvc.perform(jsonPost("/api/research/visits", Map.of("symbol", "AAPL", "section", "FINANCIALS")).with(bearer(token)))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(jsonPost("/api/journal", Map.of("body", "Bought more on the dip.")).with(bearer(token)))
                .andExpect(status().isCreated());
        mockMvc.perform(jsonPut("/api/thesis-drafts/MSFT", Map.of("content", "{\"view\":\"Cloud\"}")).with(bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(jsonPut("/api/research/progress/AAPL", Map.of("reviewedAreas", List.of("BUSINESS"))).with(bearer(token)))
                .andExpect(status().isOk());
        String thesis = mockMvc.perform(jsonPost("/api/theses", Map.of(
                                "title", "Apple thesis",
                                "symbol", "AAPL",
                                "thesisBody", "Services keep growing."))
                        .with(bearer(token)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number thesisId = JsonPath.read(thesis, "$.id");
        mockMvc.perform(jsonPost("/api/theses/" + thesisId.longValue() + "/reviews", Map.of("verdict", "STILL_VALID")).with(bearer(token)))
                .andExpect(status().isCreated());
    }

    private Long userId(Session session) {
        return userRepository.findByEmailIgnoreCase(session.email()).orElseThrow().getId();
    }

    private static Map<String, Object> onboardingPlan() {
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("goal", "BUILD_WEALTH");
        plan.put("timeHorizon", "TEN_TO_TWENTY_YEARS");
        plan.put("emergencyFund", "SEVERAL_MONTHS");
        plan.put("highInterestDebt", "NO");
        plan.put("contributionPlan", "REGULARLY");
        plan.put("monthlyContribution", 500);
        plan.put("contributionPeriod", "MONTH");
        plan.put("riskReaction", "COMFORTABLE_HOLD");
        plan.put("experience", "KNOW_BASICS");
        plan.put("knowledge", List.of("ETFS", "DIVERSIFICATION"));
        plan.put("approach", "MIX_ETFS_AND_STOCKS");
        plan.put("allocation", Map.of("etfs", 70, "stocks", 20, "bonds", 5, "cash", 5));
        plan.put("rules", List.of("Never sell in a panic."));
        plan.put("reviewCadence", "YEARLY");
        return plan;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder deleteWithBody(String path, Object payload) {
        return delete(path).contentType("application/json").content(json(payload));
    }
}
