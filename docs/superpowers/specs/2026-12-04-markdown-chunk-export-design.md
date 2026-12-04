# 分片 Markdown 预览与下载设计

## 目标

在文件详情页提供合并当前分片批次的 Markdown 预览和下载，便于阅读完整解析结果。

## 方案

采用按需生成：后端读取文件最新的、未删除 generation，按 `chunk_index` 排序，以两个换行符拼接原始 chunk 文本。相同内容通过一个 `GET /files/{id}/markdown` 接口提供；预览由前端渲染，下载由前端保存为 `.md`。不持久化导出副本，也不新增数据库结构。

已考虑并不采用 MinIO 物化导出：当前每个文件已有最新批次查询，额外保存 Markdown 会产生副本一致性与生命周期维护成本。也不只提供下载，因为需求明确包含直接查看。

## 行为

- 只导出最新且未软删的 generation，与现有分片预览一致。
- 保留 chunk 原文，不插入虚构标题、编号或 metadata；仅以 `\n\n` 分隔。
- 文件名以原文件名去掉末尾扩展名后加 `.md`，例如 `aqs.pdf` → `aqs.md`。
- 文件读取继续经过 `FileService.requireFile` 的租户校验。
- 文件没有可用 chunk 时返回 `409 CONFLICT`，前端显示空态/错误，不生成空文件。
- 预览使用 Markdown renderer，并在 `v-html` 前净化 HTML；下载返回 UTF-8 Markdown 原文。

## 验收

- 多个 generation 时只包含最新批次，并按 chunk 序号排序。
- Markdown 响应的 MIME 与下载文件名正确；中文文件名兼容。
- 缺失文件与无 chunk 均返回合适错误。
- 前端预览可显示常见 Markdown，脚本标签和危险链接不会执行。
- 不改数据库迁移；不改变现有分片分页/API 行为。
