package com.quantora.backend.industry;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IndustryFoundationTest {
    @Test
    void directoryOnlyExposesDraftMetadataAndAssociationsRequireExactIdentity() throws Exception {
        var registry = new IndustryRegistry(new ObjectMapper());
        var catalog = mock(CompanyReferenceProvider.class);
        var controller = new IndustryController(registry, catalog);
        assertThat(controller.directory()).hasSize(11);
        assertThat(controller.directory().stream().flatMap(sector -> sector.industries().stream()))
                .hasSize(6).allMatch(industry -> industry.status().equals("DRAFT"));
        assertThat(controller.detail("semiconductors").content()).isNull();
        assertThatThrownBy(() -> controller.detail("unknown")).isInstanceOf(NotFoundException.class);

        var unrelated = new CompanyReferenceProvider.Listing("unrelated", "0000123456", "NVDA", "Other issuer", "NASDAQ", false);
        var exact = new CompanyReferenceProvider.Listing("0001045810:NVDA:NASDAQ", "0001045810",
                "NVDA", "NVIDIA CORP", "NASDAQ", true);
        when(catalog.lookup(List.of("NVDA"))).thenReturn(List.of(unrelated));
        assertThat(controller.companies("semiconductors")).isEmpty();
        when(catalog.lookup(List.of("NVDA"))).thenReturn(List.of(exact));
        assertThat(controller.companies("semiconductors")).singleElement().satisfies(company -> {
            assertThat(company.companyPath()).isEqualTo("/company/NVDA");
            assertThat(company.evidence().sic()).isEqualTo("3674");
        });
        when(catalog.resolve("NVDA")).thenReturn(new CompanyReferenceProvider.ExactMatches(List.of(exact), Instant.EPOCH));
        assertThat(controller.industriesForCompany("nvda")).extracting(IndustryController.IndustrySummary::slug)
                .containsExactly("semiconductors");
        when(catalog.resolve("NVDA")).thenReturn(new CompanyReferenceProvider.ExactMatches(List.of(unrelated), Instant.EPOCH));
        assertThat(controller.industriesForCompany("NVDA")).isEmpty();
        when(catalog.resolve("NVDA")).thenReturn(new CompanyReferenceProvider.ExactMatches(List.of(exact, unrelated), Instant.EPOCH));
        assertThat(controller.industriesForCompany("NVDA")).isEmpty();

        var ambiguous = new CompanyReferenceProvider.Listing(exact.listingId(), exact.cik(), exact.symbol(), exact.name(), exact.exchange(), false);
        when(catalog.lookup(List.of("NVDA"))).thenReturn(List.of(ambiguous, unrelated));
        assertThat(controller.companies("semiconductors")).singleElement()
                .satisfies(company -> assertThat(company.companyPath()).isNull());
    }

    @Test
    void onlyTheApprovedRevisionAndDigestCanBePublished() throws Exception {
        var mapper = new ObjectMapper();
        var industry = new IndustryRegistry(mapper).find("semiconductors");
        byte[] content = """
                {"industryId":"industry:semiconductors","version":1,"language":"en","overview":"Fixture",
                 "businessModels":[],"valueChain":[],"keyDrivers":[],"risks":[],"metrics":[],"researchQuestions":[],"sources":[]}
                """.getBytes(StandardCharsets.UTF_8);
        var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        var approval = new IndustryRegistry.Approval(1, "Fixture reviewer", LocalDate.of(2026, 12, 18),
                "fixture-review", "fixture-release", digest);
        assertThat(IndustryRegistry.approvedProfile(industry, approval, content, mapper).version()).isOne();
        assertThatThrownBy(() -> IndustryRegistry.approvedProfile(industry, approval, "{}".getBytes(StandardCharsets.UTF_8), mapper))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("digest mismatch");
        var missingRelease = new IndustryRegistry.Approval(1, "Fixture reviewer", LocalDate.of(2026, 12, 18),
                "fixture-review", "", digest);
        assertThatThrownBy(() -> IndustryRegistry.approvedProfile(industry, missingRelease, content, mapper))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Missing approval");
    }
}
