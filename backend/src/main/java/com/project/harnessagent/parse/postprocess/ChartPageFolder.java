package com.project.harnessagent.parse.postprocess;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 二级兜底：版面模型对纯图表页可能一个区域都检不出来，只返回大量 text 行。
 * 没有 table/image/chart，且 text 块超过阈值时，折叠成一张整页图片区域。
 */
public final class ChartPageFolder {

    private static final int MIN_TEXT_BLOCKS = 300;

    private ChartPageFolder() {
    }

    public static boolean fold(ObjectNode page, int width, int height) {
        if (width <= 0 || height <= 0) {
            return false;
        }
        JsonNode pruned = page.get("prunedResult");
        if (!(pruned instanceof ObjectNode prunedObject)) {
            return false;
        }
        JsonNode list = prunedObject.get("parsing_res_list");
        if (!(list instanceof ArrayNode blocks) || blocks.size() <= MIN_TEXT_BLOCKS) {
            return false;
        }

        int text = 0;
        int visual = 0;
        for (JsonNode block : blocks) {
            String label = block.path("block_label").asText("");
            if ("table".equals(label)
                    || "image".equals(label)
                    || "figure".equals(label)
                    || "chart".equals(label)) {
                visual++;
            } else if ("text".equals(label)) {
                text++;
            }
        }
        if (visual > 0 || text < blocks.size() * 0.9) {
            return false;
        }

        int order = blocks.size() > 0
                ? blocks.get(0).path("block_order").asInt(1)
                : 1;
        ObjectNode image = JsonNodeFactory.instance.objectNode();
        image.put("block_label", "image");
        image.put("block_content", "整页图表/图片区域");
        image.put("block_id", -3000);
        image.put("block_order", order);
        ArrayNode bbox = image.putArray("block_bbox");
        bbox.add(0).add(0).add(width).add(height);

        blocks.removeAll();
        blocks.add(image);
        return true;
    }
}
