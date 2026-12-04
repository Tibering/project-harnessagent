# ADR 0005 向量检索按批次过滤，接受 HNSW 索引后过滤

- 状态：已接受
- 日期：2026-11-25
- 关联：`docs/db/file/spec.md`（D-21、R-019、第 8 节风险）

## 背景

重建分片时，新批次要在向量化完成前保持旧批次可检索（D-04），因此 `file_chunk` 引入
`generation`，检索只读 `file.active_chunk_generation` 指向的批次。

pgvector 的 HNSW 索引只支持单表表达式和表内过滤条件，无法把
`generation = file.active_chunk_generation` 这样的条件放进索引扫描。结果是“先按向量取候选，
再过滤批次”，候选集会被旧批次占位，可能凑不满 top-k。

当时的备选：

1. 按 active 集合重建索引 —— 每次切换都要 `REINDEX`，重建期间检索不可用。
2. 引入 Milvus / Qdrant 等支持标量过滤的向量库 —— 多一个组件，删除与批次切换要和 PG 做跨库一致性。
3. 索引后过滤 + 迭代扫描 —— 不换组件，靠查询参数和后续调优兜底。

## 决定

1. HNSW 索引保持 `(embedding vector_cosine_ops) WHERE deleted_at IS NULL`，`generation` 不进索引。
2. 检索 SQL 显式加 `deleted_at IS NULL AND generation = :active`，并接受“可能不足 top-k”。
3. 体验期（chunk < 10 万）不做额外处理；上量后按压测二选一：
   `SET hnsw.iterative_scan = relaxed_order`（pgvector ≥ 0.8），或把索引缩小到 active 集合。
4. 不为此引入独立向量库。

## 后果

- 重建分片期间，检索结果可能少于期望条数，且召回率随旧批次占比下降。
- 需要在压测里量化损失；如果不可接受，退路是“每个文件只保留一个批次向量”（重建期间暂不可检索），
  或迁移到支持标量过滤的向量库——两者的取舍要重新走 ADR。
- 旧批次在 active 切换的同事务里软删，因此“旧批次占位”只存在于重建窗口，不是长期状态。
