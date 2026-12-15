package com.project.harnessagent.parse.postprocess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class ChartPageFolderTest {

    @Test
    void foldsPageWithHundredsOfTextLines() {
        ObjectNode page = pageWithTextBlocks(350);

        assertTrue(ChartPageFolder.fold(page, 100, 200));

        ArrayNode blocks = (ArrayNode) page.path("prunedResult").path("parsing_res_list");
        assertEquals(1, blocks.size());
        assertEquals("image", blocks.get(0).path("block_label").asText());
        assertEquals(1, blocks.get(0).path("block_order").asInt());
    }

    @Test
    void keepsNormalTextPage() {
        ObjectNode page = pageWithTextBlocks(100);

        assertFalse(ChartPageFolder.fold(page, 100, 200));
        assertEquals(100, page.path("prunedResult").path("parsing_res_list").size());
    }

    @Test
    void keepsPageThatAlreadyHasVisualBlock() {
        ObjectNode page = pageWithTextBlocks(350);
        ((ArrayNode) page.path("prunedResult").path("parsing_res_list"))
                .addObject()
                .put("block_label", "table");

        assertFalse(ChartPageFolder.fold(page, 100, 200));
    }

    private static ObjectNode pageWithTextBlocks(int count) {
        ObjectNode page = JsonNodeFactory.instance.objectNode();
        ArrayNode blocks = page.putObject("prunedResult").putArray("parsing_res_list");
        for (int i = 0; i < count; i++) {
            blocks.addObject().put("block_label", "text").put("block_content", "line " + i);
        }
        return page;
    }
}
