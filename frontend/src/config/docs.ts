export interface DocApi {
  method: 'GET' | 'POST' | 'PUT' | 'DELETE'
  path: string
  note?: string
}

export interface ComponentDoc {
  /** 对应菜单项的 key。 */
  key: string
  /** 一句话用途。 */
  summary: string
  /** 这个组件具体展示什么。 */
  details: string[]
  /** 依赖的后端接口；为空表示纯前端。 */
  apis: DocApi[]
  /** ready = 全部接入；partial = 部分接口已接入；prototype = 仅前端原型；placeholder = 占位。 */
  status: 'ready' | 'partial' | 'prototype' | 'placeholder'
  /** 补充说明，例如数据来源或后续计划。 */
  note?: string
}

/**
 * 各业务组件的说明，随组件一起维护。
 * 新增组件后在这里补一条；缺失的组件在文档页会显示「待补充」。
 */
export const COMPONENT_DOCS: ComponentDoc[] = [
  {
    key: 'overview',
    summary: '检查前端、后端、数据库三处是否连通。',
    details: [
      '后端健康状态与数据库连通性（读取 actuator 聚合结果）',
      '支持手动「重新检测」，结果分为检测中、成功、失败三态',
    ],
    apis: [
      { method: 'GET', path: '/api/actuator/health', note: '不套 ApiResponse 信封' },
    ],
    status: 'ready',
    note: '健康检查接口不受体验期身份拦截器约束，未登录也能访问。',
  },
  {
    key: 'files',
    summary: '上传文档，查看解析、分片与向量化状态；同页附设计稿与 DDL。',
    details: [
      '列表：可勾选多份 PDF 后选择流程方案批量解析；非 PDF 不能进入本期流程',
      '回收站：软删保留 30 天，可恢复（同内容已被新文件占用时拒绝）或彻底删除',
      '上传抽屉：拖拽文件/文件夹或分别选择，逐个校验类型与 20MB 上限，带上传进度与拒绝汇总；同名不覆盖',
      '解析：方案版本、状态图、区域规则、OCR 和分片参数全部显式配置；运行中轮询单文件状态，结束后刷新预览',
      '详情：文件信息（含最后操作人/时间）、横向摄取进度、分片分页预览、知识库引用（当前恒为 0）；删除需二次确认',
      '设计稿：技术选型、关键不变量、上传 / 摄取 / 删除三条主流程、接口与错误码',
      'DDL：三张表的关系图与 schema.sql 原文，含分片批次 generation 与 active_chunk_generation',
    ],
    apis: [
      { method: 'POST', path: '/api/files', note: 'multipart 单文件，返回 { file, deduplicated }' },
      { method: 'GET', path: '/api/files', note: 'view / status / keyword / page / size' },
      { method: 'GET', path: '/api/files/{id}', note: '详情，不含 chunks' },
      { method: 'GET', path: '/api/files/{id}/chunks', note: '分片分页，默认 20' },
      { method: 'GET', path: '/api/processing/profiles', note: '当前租户可选流程方案与最新版本' },
      { method: 'GET', path: '/api/processing/profiles/{code}/versions/{revision}', note: '读取固定版本配置与限额' },
      { method: 'POST', path: '/api/processing/runs', note: '以指定方案版本创建 PDF 批次运行' },
      { method: 'GET', path: '/api/processing/runs/{id}', note: '批次与每个 PDF 的处理状态' },
      { method: 'DELETE', path: '/api/files/{id}', note: '软删' },
      { method: 'POST', path: '/api/files/{id}/restore', note: '恢复' },
      { method: 'POST', path: '/api/files/{id}/purge', note: '不可逆删除' },
    ],
    status: 'partial',
    note: '部分接入：上传、文件管理、PDF 版面解析/OCR/分片已接真实后端；向量化与 RAG 仍为下一阶段。PDF 流程见 docs/design/pdf-processing.md，文件域见 docs/db/file/spec.md。',
  },
]
