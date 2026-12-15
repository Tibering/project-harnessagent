import { http, type ApiEnvelope } from '@/lib/http'
import type { LayoutBlock, LayoutPageResult } from './ocr'

export interface ParseResultSummary {
  id: string
  fileId: string
  fileName: string
  ext: string
  jobId: string
  generation: number
  pageCount: number
  blockCount: number
  tableCount: number
  formulaCount: number
  imageCount: number
  parserVersion: string
  createdAt: string
}

export interface ParsePageSummary {
  pageNo: number
  width: number
  height: number
  pageKey: string
  blockCount: number
  tableCount: number
  formulaCount: number
  imageCount: number
}

export interface ParseManifest {
  resultId: string
  fileId: string
  fileName: string
  jobId: string
  generation: number
  parserVersion: string
  schemaVersion: string
  createdAt: string
  pageCount: number
  pages: ParsePageSummary[]
}

export interface ParseResultDetail {
  result: ParseResultSummary
  manifest: ParseManifest
}

export interface ParsePageData extends LayoutPageResult {
  blocks?: LayoutBlock[]
}

export async function fetchParseResults(keyword = ''): Promise<ParseResultSummary[]> {
  const { data } = await http.get<ApiEnvelope<ParseResultSummary[]>>('/parse/results', {
    params: { keyword: keyword.trim() || undefined },
  })
  return data.data
}

export async function fetchParseResult(id: string): Promise<ParseResultDetail> {
  const { data } = await http.get<ApiEnvelope<ParseResultDetail>>(`/parse/results/${id}`)
  return data.data
}

export async function fetchParsePage(id: string, pageNo: number): Promise<ParsePageData> {
  const { data } = await http.get<ApiEnvelope<ParsePageData>>(
    `/parse/results/${id}/pages/${pageNo}`,
  )
  return data.data
}

export async function deleteParseResult(id: string): Promise<ParseResultSummary> {
  const { data } = await http.delete<ApiEnvelope<ParseResultSummary>>(`/parse/results/${id}`)
  return data.data
}

/** 裁剪图直接给 img src 用；key 由后端返回，调用方不要再拼。 */
export function parseArtifactUrl(resultId: string, key: string): string {
  return `/api/parse/results/${resultId}/artifacts?key=${encodeURIComponent(key)}`
}
