package com.quantora.backend.marketdata.sec;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class SecBusinessExtractorTest {
    @Test
    void skipsContentsAndHiddenMarkupAndStopsSegmentNoteBeforeAuditorReport() throws Exception {
        String detail = """
                The issuer describes its operating model, reportable businesses, and exposure to changes in demand in the filed report.
                """;
        String html = """
                <table><tr><td><a href="#item1">Item 1. Business</a></td></tr>
                <tr><td><a href="#risks">Item 1A. Risk Factors</a></td></tr>
                <tr><td><a href="#discussion">Item 7. Management Discussion</a></td></tr></table>
                <h2 id="item1">Item 1. Business</h2><p>%1$s</p><p>%1$s</p>
                <div style="display: none"><p>Hidden XBRL text</p></div>
                <script>alert('not content')</script>
                <h2 id="risks">Item 1A. Risk Factors</h2><p>%1$s</p><p>%1$s</p>
                <h2>Item 1B. Unresolved Staff Comments</h2>
                <h2 id="discussion">Item 7. Management Discussion</h2><p>%1$s</p><p>%1$s</p>
                <h2>Item 8. Financial Statements and Supplementary Data</h2>
                <h3>Note 18 — Segment Information and Geographic Data</h3><p>%1$s</p>
                <table><tr><th scope="col">Segment</th><th scope="col">Year</th></tr>
                <tr><td>Reportable business</td><td>2026</td></tr></table>
                <h3>Report of Independent Registered Public Accounting Firm</h3>
                <p>Auditor material does not belong to the segment note.</p>
                <h2>Item 9. Changes in Accountants</h2>
                """.formatted(detail);
        var sections = SecBusinessExtractor.extract(html.getBytes(StandardCharsets.UTF_8));
        assertThat(sections).extracting(SecBusinessExtractor.Section::id)
                .containsExactly("business", "risks", "management", "segments");
        assertThat(sections.getFirst().blocks()).hasSize(2).allMatch(block -> block.text().equals(detail.strip()));
        assertThat(sections.getLast().blocks()).hasSize(2);
        var table = sections.getLast().blocks().getLast();
        assertThat(table.rows().getFirst().getFirst()).isEqualTo(new SecBusinessExtractor.Cell("Segment", 1, 1, true));
    }
}
