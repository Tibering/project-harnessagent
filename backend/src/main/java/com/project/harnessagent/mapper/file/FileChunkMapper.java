package com.project.harnessagent.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.project.harnessagent.entity.file.FileChunkEntity;
import java.util.UUID;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface FileChunkMapper extends BaseMapper<FileChunkEntity> {

    @Select("""
            SELECT c.id, c.chunk_index, c.token_count, c.content,
                   (c.embedding IS NOT NULL) AS vectorized
            FROM file_chunk c
            WHERE c.file_id = #{fileId} AND c.deleted_at IS NULL
              AND c.generation = (
                  SELECT max(c2.generation) FROM file_chunk c2
                  WHERE c2.file_id = #{fileId} AND c2.deleted_at IS NULL
              )
            ORDER BY c.chunk_index
            """)
    List<FileChunkRow> selectLatestContent(@Param("fileId") UUID fileId);

    @Select("""
            SELECT c.id, c.chunk_index, c.token_count, c.content,
                   (c.embedding IS NOT NULL) AS vectorized
            FROM file_chunk c
            WHERE c.file_id = #{fileId} AND c.deleted_at IS NULL
              AND c.generation = (
                  SELECT max(c2.generation) FROM file_chunk c2
                  WHERE c2.file_id = #{fileId} AND c2.deleted_at IS NULL
              )
            ORDER BY c.chunk_index
            """)
    IPage<FileChunkRow> selectChunkPage(
            Page<FileChunkRow> page, @Param("fileId") UUID fileId);

    @Select("""
            SELECT count(*) FROM file_chunk c
            WHERE c.file_id = #{fileId} AND c.deleted_at IS NULL
              AND c.generation = (
                  SELECT max(c2.generation) FROM file_chunk c2
                  WHERE c2.file_id = #{fileId} AND c2.deleted_at IS NULL
              )
            """)
    long countLatest(@Param("fileId") UUID fileId);

    @Update("""
            UPDATE file_chunk SET deleted_at = now()
            WHERE file_id = #{fileId} AND deleted_at IS NULL
              AND generation <> #{keepGeneration}
            """)
    int softDeleteInactive(
            @Param("fileId") UUID fileId, @Param("keepGeneration") int keepGeneration);

    @Delete("DELETE FROM file_chunk WHERE file_id = #{fileId}")
    int hardDeleteByFile(@Param("fileId") UUID fileId);

    @Select("SELECT coalesce(max(generation), 0) FROM file_chunk WHERE file_id = #{fileId}")
    int maxGeneration(@Param("fileId") UUID fileId);
}
