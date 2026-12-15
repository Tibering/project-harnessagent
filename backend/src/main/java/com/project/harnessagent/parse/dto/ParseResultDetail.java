package com.project.harnessagent.parse.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** 详情：数据库元数据 + MinIO 里的 manifest。 */
public record ParseResultDetail(ParseResultView result, JsonNode manifest) {
}
