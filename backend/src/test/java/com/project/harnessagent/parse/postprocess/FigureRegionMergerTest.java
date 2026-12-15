package com.project.harnessagent.parse.postprocess;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;

class FigureRegionMergerTest {

    @Test
    void replacesCoarseChartBlockWithSubFigures() {
        ObjectNode page = pageWithChart();

        int added = FigureRegionMerger.merge(page, List.of(
                new int[] {0, 0, 300, 250},
                new int[] {300, 0, 600, 250},
                new int[] {0, 250, 300, 500},
                new int[] {300, 250, 600, 500},
                new int[] {0, 500, 300, 800},
                new int[] {300, 500, 600, 800}));

        assertEquals(6, added);
        assertEquals(6, blocks(page).size());
        assertEquals("image", blocks(page).get(0).path("block_label").asText());
        assertEquals(7, blocks(page).get(0).path("block_order").asInt());
    }

    @Test
    void keepsChartWhenOnlyOneNativeFigure() {
        ObjectNode page = pageWithChart();

        int added = FigureRegionMerger.merge(page, List.of(new int[] {0, 0, 600, 800}));

        assertEquals(0, added);
        assertEquals(1, blocks(page).size());
        assertEquals("chart", blocks(page).get(0).path("block_label").asText());
    }

    @Test
    void keepsTextBlocksWhenReplacingChart() {
        ObjectNode page = pageWithChart();
        blocks(page).addObject().put("block_label", "text").put("block_content", "hello");

        FigureRegionMerger.merge(page, List.of(
                new int[] {0, 0, 300, 400},
                new int[] {300, 0, 600, 400}));

        ArrayNode blocks = blocks(page);
        assertEquals(3, blocks.size());
        assertEquals("text", blocks.get(0).path("block_label").asText());
    }

    private static ObjectNode pageWithChart() {
        ObjectNode page = JsonNodeFactory.instance.objectNode();
        ObjectNode chart = page.putObject("prunedResult").putArray("parsing_res_list").addObject();
        chart.put("block_label", "chart");
        chart.put("block_order", 7);
        ArrayNode box = chart.putArray("block_bbox");
        for (int value : new int[] {0, 0, 600, 800}) {
            box.add(value);
        }
        return page;
    }

    private static ArrayNode blocks(ObjectNode page) {
        return (ArrayNode) page.path("prunedResult").path("parsing_res_list");
    }
}
