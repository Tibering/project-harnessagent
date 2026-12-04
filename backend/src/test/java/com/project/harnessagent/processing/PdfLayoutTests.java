package com.project.harnessagent.processing;

import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionType;
import com.project.harnessagent.processing.config.WorkflowConfigParser;
import com.project.harnessagent.processing.pdf.PdfLayout;
import com.project.harnessagent.processing.pdf.PdfLayout.LayoutParams;
import com.project.harnessagent.processing.pdf.PdfLayout.Region;
import com.project.harnessagent.processing.pdf.PdfLayoutReader;
import com.project.harnessagent.processing.pdf.RegionClassifier;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class PdfLayoutTests {

    @TempDir
    Path temp;

    private final PdfLayoutReader reader = new PdfLayoutReader();
    private final RegionClassifier classifier = new RegionClassifier();

    @Test
    void readsLinesAndKeepsTextForSingleColumnPage() throws Exception {
        Path pdf = PdfFixtures.singleColumn(temp);

        PdfLayout layout = reader.read(pdf, params());

        assertThat(layout.pageCount()).isEqualTo(1);
        PdfLayout.Page page = layout.page(1);
        assertThat(page.charCount()).isGreaterThan(20);
        assertThat(page.text()).contains("first body paragraph");
    }

    @Test
    void classifiesHeaderAndDropsItInAggregationOrdering() throws Exception {
        Path pdf = PdfFixtures.singleColumn(temp);

        PdfLayout layout = reader.read(pdf, params());
        List<Region> regions = classifier.classify(layout.page(1), params());

        assertThat(regions).anyMatch(region -> region.type() == RegionType.HEADER
                && region.text().contains("Company Confidential"));
        assertThat(regions).noneMatch(region ->
                region.type() == RegionType.HEADER && region.text().contains("Quarterly Report"));
    }

    @Test
    void readsTwoColumnsLeftBeforeRight() throws Exception {
        Path pdf = PdfFixtures.twoColumn(temp);

        PdfLayout layout = reader.read(pdf, params());
        List<Region> regions = classifier.classify(layout.page(1), params());

        List<Region> body = regions.stream()
                .filter(region -> region.type() == RegionType.BODY)
                .toList();
        assertThat(body).isNotEmpty();
        String first = body.get(0).text();
        assertThat(first).contains("Left column");
        assertThat(body).anyMatch(region -> region.text().contains("Right column"));
    }

    @Test
    void imageOnlyPageHasNoExtractableLines() throws Exception {
        Path pdf = PdfFixtures.imageOnly(temp);

        PdfLayout layout = reader.read(pdf, params());

        assertThat(layout.page(1).charCount()).isZero();
        assertThat(layout.page(1).lines()).isEmpty();
    }

    private LayoutParams params() {
        WorkflowConfig config = new WorkflowConfigParser().parse(TestProfiles.json());
        return LayoutParams.from(config.steps().get(0));
    }
}
