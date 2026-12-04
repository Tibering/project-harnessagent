package com.project.harnessagent.processing.handler;

import com.project.harnessagent.processing.PipelineContext;
import com.project.harnessagent.processing.PipelineContext.Block;
import com.project.harnessagent.processing.config.StepParams;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfig.RegionRule;
import com.project.harnessagent.processing.config.WorkflowConfig.Step;
import com.project.harnessagent.processing.pdf.PdfLayout.Region;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 按阅读序（页 → 区域号）聚合区域：丢弃配置为 drop 的类型，套用前缀；
 * 同页相邻且同类型的区域用配置的分隔符合并，减少碎片。
 */
@Component
public class AggregateHandler implements PdfStepHandler {

    @Override
    public String id() {
        return "reading-order";
    }

    @Override
    public void execute(PipelineContext context, Step step) {
        String separator = StepParams.of(step).text("regionSeparator");
        WorkflowConfig config = context.config();
        List<Region> ordered = new ArrayList<>(context.regions());
        ordered.sort(Comparator.comparingInt(Region::pageNo).thenComparingInt(Region::order));

        List<Block> blocks = new ArrayList<>();
        Block pending = null;
        for (Region region : ordered) {
            RegionRule rule = config.regions().get(region.type());
            if (rule == null || rule.action() == WorkflowConfig.Action.DROP) {
                continue;
            }
            String text = normalize(region.text());
            if (text.isEmpty()) {
                continue;
            }
            String content = rule.prefix() + text;
            if (pending != null
                    && pending.pageNo() == region.pageNo()
                    && pending.type() == region.type()
                    && pending.order() + 1 == region.order()) {
                pending = new Block(pending.regionId(), pending.pageNo(), pending.order(),
                        pending.type(), pending.text() + separator + content);
                continue;
            }
            if (pending != null) {
                blocks.add(pending);
            }
            pending = new Block(region.id(), region.pageNo(), region.order(),
                    region.type(), content);
        }
        if (pending != null) {
            blocks.add(pending);
        }
        context.setBlocks(blocks);
    }

    private String normalize(String text) {
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            String cleaned = line.stripTrailing();
            if (cleaned.isEmpty() && builder.isEmpty()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(cleaned);
        }
        return builder.toString().trim();
    }
}
