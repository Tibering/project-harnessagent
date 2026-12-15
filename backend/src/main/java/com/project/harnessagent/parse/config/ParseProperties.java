package com.project.harnessagent.parse.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 解析结果后处理开关。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "harness.parse")
public class ParseProperties {

    /** 一级兜底：用 PDF 原生图框拆分/补全 V3 的视觉块。 */
    private boolean figureFallbackEnabled = true;

    /** 二级兜底：无原生图框且整页都是零散文本时，折叠成整页图片。 */
    private boolean chartPageFallbackEnabled = true;
}
