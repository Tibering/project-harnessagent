package com.project.harnessagent.mapper.processing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.processing.ProcessingRunItemEntity;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface ProcessingRunItemMapper extends BaseMapper<ProcessingRunItemEntity> {

    @Select("""
            SELECT * FROM processing_run_item
            WHERE run_id = #{runId}
            ORDER BY created_at, id
            """)
    List<ProcessingRunItemEntity> selectByRun(@Param("runId") UUID runId);

    @Select("""
            SELECT * FROM processing_run_item
            WHERE status = 'pending'
               OR (status = 'running' AND updated_at < #{staleBefore})
            ORDER BY created_at
            LIMIT #{limit}
            """)
    List<ProcessingRunItemEntity> selectRecoverable(
            @Param("staleBefore") OffsetDateTime staleBefore, @Param("limit") int limit);

    @Update("""
            UPDATE processing_run_item
            SET status = 'running', stage = #{stage},
                started_at = coalesce(started_at, now()), updated_at = now()
            WHERE id = #{id} AND status = 'pending'
            """)
    int markRunning(@Param("id") UUID id, @Param("stage") String stage);

    @Update("""
            UPDATE processing_run_item SET stage = #{stage}, updated_at = now()
            WHERE id = #{id} AND status = 'running'
            """)
    int updateStage(@Param("id") UUID id, @Param("stage") String stage);

    @Update("""
            UPDATE processing_run_item
            SET status = 'succeeded', stage = #{stage}, generation = #{generation},
                chunk_count = #{chunkCount}, failure_reason = NULL,
                finished_at = now(), updated_at = now()
            WHERE id = #{id}
            """)
    int markSucceeded(
            @Param("id") UUID id,
            @Param("stage") String stage,
            @Param("generation") int generation,
            @Param("chunkCount") int chunkCount);

    @Update("""
            UPDATE processing_run_item
            SET status = 'pending', attempt = attempt + 1,
                failure_reason = #{reason}, updated_at = now()
            WHERE id = #{id}
            """)
    int markRetry(@Param("id") UUID id, @Param("reason") String reason);

    @Update("""
            UPDATE processing_run_item
            SET status = 'failed', attempt = attempt + 1,
                failure_reason = #{reason}, finished_at = now(), updated_at = now()
            WHERE id = #{id}
            """)
    int markExhausted(@Param("id") UUID id, @Param("reason") String reason);
}
