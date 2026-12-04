package com.project.harnessagent.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.project.harnessagent.entity.file.FileEntity;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface FileMapper extends BaseMapper<FileEntity> {

    @Select("""
            <script>
            SELECT f.id, f.name, f.ext, f.size_bytes, f.status, f.uploader_name,
                   f.last_operator_name, f.last_operated_at, f.created_at, f.deleted_at,
                   COALESCE(ch.cnt, 0) AS chunk_count
            FROM file f
            LEFT JOIN LATERAL (
                SELECT count(*)::int AS cnt
                FROM file_chunk c
                WHERE c.file_id = f.id AND c.deleted_at IS NULL
                  AND c.generation = (
                      SELECT max(c2.generation) FROM file_chunk c2
                      WHERE c2.file_id = f.id AND c2.deleted_at IS NULL
                  )
            ) ch ON TRUE
            WHERE f.tenant_id = #{tenantId}
            <choose>
                <when test="trash">AND f.deleted_at IS NOT NULL</when>
                <otherwise>AND f.deleted_at IS NULL</otherwise>
            </choose>
            <if test="!trash and status != null and status != ''">AND f.status = #{status}</if>
            <if test="keyword != null and keyword != ''">
                AND (f.name ILIKE CONCAT('%', #{keyword}, '%')
                     OR f.uploader_name ILIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <choose>
                <when test="trash">ORDER BY f.deleted_at DESC</when>
                <otherwise>ORDER BY f.created_at DESC</otherwise>
            </choose>
            </script>
            """)
    IPage<FileRow> selectFilePage(
            Page<FileRow> page,
            @Param("tenantId") String tenantId,
            @Param("trash") boolean trash,
            @Param("status") String status,
            @Param("keyword") String keyword);

    @Select("""
            SELECT id, storage_key FROM file
            WHERE deleted_at IS NOT NULL AND deleted_at < #{before}
            ORDER BY deleted_at
            LIMIT #{limit}
            """)
    List<ExpiredFileRow> selectExpired(
            @Param("before") OffsetDateTime before, @Param("limit") int limit);

    @Select("SELECT storage_key FROM file")
    List<String> selectAllStorageKeys();

    @Select("SELECT count(*) FROM file WHERE storage_key = #{key}")
    long countByStorageKey(@Param("key") String key);

    @Update("""
            UPDATE file SET deleted_at = now(), last_operator_name = #{operator},
                            last_operated_at = now(), updated_at = now()
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted_at IS NULL
              AND status NOT IN ('chunking', 'embedding')
            """)
    int softDelete(
            @Param("id") UUID id,
            @Param("tenantId") String tenantId,
            @Param("operator") String operator);

    @Update("""
            UPDATE file SET deleted_at = NULL, last_operator_name = #{operator},
                            last_operated_at = now(), updated_at = now()
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted_at IS NOT NULL
            """)
    int restore(
            @Param("id") UUID id,
            @Param("tenantId") String tenantId,
            @Param("operator") String operator);

    @Update("""
            UPDATE file SET status = 'pending', failure_reason = NULL,
                            last_operator_name = #{operator}, last_operated_at = now(),
                            updated_at = now()
            WHERE id = #{id}
            """)
    int resetToPending(@Param("id") UUID id, @Param("operator") String operator);

    @Update("""
            UPDATE file SET status = #{status}, failure_reason = #{reason},
                            chunk_spec_version = #{chunkSpecVersion},
                            parser_version = #{parserVersion},
                            last_operator_name = #{operator}, last_operated_at = now(),
                            updated_at = now()
            WHERE id = #{id}
            """)
    int updateProcessingStatus(
            @Param("id") UUID id,
            @Param("status") String status,
            @Param("reason") String reason,
            @Param("chunkSpecVersion") String chunkSpecVersion,
            @Param("parserVersion") String parserVersion,
            @Param("operator") String operator);

    class ExpiredFileRow {

        private UUID id;

        private String storageKey;

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getStorageKey() {
            return storageKey;
        }

        public void setStorageKey(String storageKey) {
            this.storageKey = storageKey;
        }
    }
}
