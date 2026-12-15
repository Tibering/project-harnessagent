package com.project.harnessagent.parse.postprocess;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class BlockOrderNormalizerTest {

    @Test
    void sortsByOrderThenBboxAndRewritesSequentialOrder() {
        ObjectNode page = JsonNodeFactory.instance.objectNode();
        ArrayNode blocks = page.putObject("prunedResult").putArray("parsing_res_list");
        add(blocks, "a", 5, 10, 10);
        add(blocks, "b", 1, 100, 20);
        add(blocks, "c", 1, 10, 30);
        add(blocks, "d", 0, 50, 40);

        BlockOrderNormalizer.normalize(page);

        assertEquals(4, blocks.size());
        assertEquals("d", blocks.get(0).path("block_content").asText());
        assertEquals("c", blocks.get(1).path("block_content").asText());
        assertEquals("b", blocks.get(2).path("block_content").asText());
        assertEquals("a", blocks.get(3).path("block_content").asText());
        for (int i = 0; i < blocks.size(); i++) {
            assertEquals(i + 1, blocks.get(i).path("block_order").asInt());
        }
    }

    @Test
    void handlesMissingOrderAndBbox() {
        ObjectNode page = JsonNodeFactory.instance.objectNode();
        ArrayNode blocks = page.putObject("prunedResult").putArray("parsing_res_list");
        blocks.addObject().put("block_content", "no-order");
        add(blocks, "with-order", 2, 20, 20);

        BlockOrderNormalizer.normalize(page);

        assertEquals("with-order", blocks.get(0).path("block_content").asText());
        assertEquals("no-order", blocks.get(1).path("block_content").asText());
    }

    private static void add(ArrayNode blocks, String text, int order, int top, int left) {
        ObjectNode block = blocks.addObject();
        block.put("block_content", text);
        block.put("block_order", order);
        ArrayNode bbox = block.putArray("block_bbox");
        bbox.add(left).add(top).add(left + 10).add(top + 10);
    }
}
