package com.project.harnessagent.mapper.processing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.processing.ProcessingRunEntity;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface ProcessingRunMapper extends BaseMapper<ProcessingRunEntity> {

    @Update("""
            UPDATE processing_run
            SET status = #{status}, updated_at = now(), finished_at = #{finishedAt}
            WHERE id = #{id}
            """)
    int updateStatus(
            @Param("id") UUID id,
            @Param("status") String status,
            @Param("finishedAt") OffsetDateTime finishedAt);
}
