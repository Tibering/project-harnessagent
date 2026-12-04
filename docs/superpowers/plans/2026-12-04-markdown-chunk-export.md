# Markdown Chunk Preview and Download Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a user preview the latest file chunk generation as rendered Markdown and download the same content as a `.md` file.

**Architecture:** Add one tenant-scoped backend endpoint that assembles the latest non-deleted generation in order. The frontend fetches that Markdown for an in-app sanitized preview and creates a browser download; no export copy is persisted.

**Tech Stack:** Java 21 / Spring Boot 3.5 / MyBatis-Plus / PostgreSQL; Vue 3 / TypeScript / Axios; `marked` + `dompurify` for safe rendering.

**Spec:** `docs/superpowers/specs/2026-12-04-markdown-chunk-export-design.md`

## Global Constraints

- Use only the latest non-deleted generation, ordered by `chunk_index`.
- Preserve raw chunk text; join chunks with `\n\n`, without synthetic chunk headings or numbering.
- Keep file access through `FileService.requireFile` so tenant isolation is enforced.
- Return conflict when a file has no current chunks; do not generate an empty Markdown document.
- Do not add a table, migration, or persisted copy.
- Sanitize rendered Markdown before assigning it to `v-html`.

## Review Focus

- Multiple generations: export only the newest and do not duplicate history; backend API test.
- Out-of-order inserted chunks: output follows `chunk_index`; backend API test.
- No chunks: return 409 and front end shows a clear state; backend API test and preview state test.
- Filename with Unicode/quotes: valid safe `Content-Disposition` filename and `.md` browser name; backend test.
- Untrusted Markdown with script/event attributes/javascript URLs: no active markup after sanitization; frontend security test.

---

### Task 1: Tenant-scoped Markdown export endpoint

**Files:**
- Modify: `backend/src/main/java/com/project/harnessagent/mapper/file/FileChunkMapper.java`
- Modify: `backend/src/main/java/com/project/harnessagent/service/file/FileService.java`
- Modify: `backend/src/main/java/com/project/harnessagent/controller/file/FileController.java`
- Create: `backend/src/main/java/com/project/harnessagent/dto/file/MarkdownDocument.java`
- Test: `backend/src/test/java/com/project/harnessagent/controller/file/FileApiTests.java`

**Interfaces:**
- Produces: `FileChunkMapper.selectLatestContent(UUID fileId) -> List<FileChunkRow>`; `FileService.markdown(UUID id) -> MarkdownDocument(filename, content)`; `GET /files/{id}/markdown` returns `text/markdown;charset=UTF-8` with `Content-Disposition: attachment`.

- [x] **Step 1: Write failing API tests** for latest-generation-only output/order/separator, missing-chunk conflict, and UTF-8 filename header.
- [x] **Step 2: Run** `cd backend && mvn -Dtest=FileApiTests test`; expected: the new assertions fail because `/files/{id}/markdown` has no handler yet (current Spring fallback reaches `NoResourceFoundException`, wrapped as HTTP 500).
- [x] **Step 3: Implement latest-generation mapper query** using `deleted_at IS NULL`, `max(generation)`, and `ORDER BY chunk_index`.
- [x] **Step 4: Implement service/controller**: reuse `requireFile`; reject an empty result with `CONFLICT`; remove the source extension and append `.md`; return UTF-8 Markdown and RFC 5987 filename.
- [x] **Step 5: Run** `cd backend && mvn -Dtest=FileApiTests test`; expected: all File API tests pass.
- [x] **Step 6: Commit** `feat: 导出最新分片为Markdown`.

### Task 2: In-app preview and Markdown download

**Files:**
- Modify: `frontend/package.json`, `frontend/pnpm-lock.yaml`
- Modify: `frontend/src/api/files.ts`
- Test: `frontend/src/api/files.spec.ts`
- Create: `frontend/src/lib/markdown.ts`
- Create: `frontend/src/lib/markdown.spec.ts`
- Create: `frontend/src/components/home/files/MarkdownPreviewDialog.vue`
- Test: `frontend/src/components/home/files/MarkdownPreviewDialog.spec.ts`
- Modify: `frontend/src/components/home/files/FilesPanel.vue`
- Modify: `docs/design/file-management.md`

**Interfaces:**
- Produces: `fetchMarkdown(id: string) -> Promise<{ content: string; filename: string }>`; `renderMarkdown(source: string) -> string` (sanitized HTML); `markdownDownloadName(originalName: string) -> string`.
- Consumes: Task 1's `/files/{id}/markdown` response and headers.

- [x] **Step 1: Add dependencies** `marked`, `dompurify`, and `jsdom` (test-only); commit the lockfile with the existing pnpm version.
- [x] **Step 2: Write failing tests** for Markdown heading/list rendering, script/event/javascript URL removal, and source filename to `.md` conversion.
- [x] **Step 3: Run** `cd frontend && pnpm vitest run src/lib/markdown.spec.ts`; expected: FAIL because helpers are not implemented.
- [x] **Step 4: Implement API/helper functions**: fetch endpoint as text, parse `Content-Disposition`, render via `marked`, sanitize through DOMPurify, and derive `.md` download name.
- [x] **Step 5: Write the component test first**: mount the dialog under jsdom with `createApp`, mock only the HTTP boundary, and assert fetched Markdown is rendered and download control is available.
- [x] **Step 6: Implement `MarkdownPreviewDialog.vue`** with loading/error/empty states, sanitized readable preview, and download button; accept `open` and `Pick<FileItem, 'id' | 'name'> | null` props and emit `close`.
- [x] **Step 7: Verify the component test** `cd frontend && pnpm vitest run src/components/home/files/MarkdownPreviewDialog.spec.ts`; expected: PASS.
- [x] **Step 8: Add detail actions** to `FilesPanel.vue`; hide/disable when there are no chunks and refresh the dialog data from the selected file.
- [x] **Step 9: Update file-management documentation** with preview/export endpoint.
- [x] **Step 10: Verify** `cd frontend && pnpm lint && pnpm test && pnpm build`; expected: clean lint, all tests passing, production build successful.
- [x] **Step 11: Commit** `feat: 支持预览和下载分片Markdown`.
