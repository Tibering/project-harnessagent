package com.project.harnessagent.mapper.parse;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.parse.ParseResultEntity;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ParseResultMapper extends BaseMapper<ParseResultEntity> {

    @Select("""
            <script>
            SELECT r.id, r.file_id, f.name AS file_name, f.ext, r.job_id, r.generation,
                   r.page_count, r.block_count, r.table_count, r.formula_count,
                   r.image_count, r.parser_version, r.created_at
            FROM document_parse_result r
            JOIN file f ON f.id = r.file_id
            WHERE r.tenant_id = #{tenantId}
              AND r.deleted_at IS NULL
              AND f.deleted_at IS NULL
            <if test="keyword != null and keyword != ''">
              AND f.name ILIKE CONCAT('%', #{keyword}, '%')
            </if>
            ORDER BY r.created_at DESC
            </script>
            """)
    List<ParseResultRow> selectResultList(
            @Param("tenantId") String tenantId,
            @Param("keyword") String keyword);

    @Select("SELECT COALESCE(max(generation), 0) FROM document_parse_result WHERE file_id = #{fileId}")
    int selectMaxGeneration(@Param("fileId") UUID fileId);

    @Select("""
            SELECT * FROM document_parse_result
            WHERE file_id = #{fileId} AND deleted_at IS NULL
            """)
    List<ParseResultEntity> selectByFileId(@Param("fileId") UUID fileId);
}
