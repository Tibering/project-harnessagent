package com.project.harnessagent.mapper.processing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.processing.ProcessingProfileVersionEntity;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ProcessingProfileVersionMapper
        extends BaseMapper<ProcessingProfileVersionEntity> {

    @Select("""
            SELECT coalesce(max(revision), 0) FROM processing_profile_version
            WHERE profile_id = #{profileId}
            """)
    int maxRevision(@Param("profileId") UUID profileId);

    @Select("""
            SELECT * FROM processing_profile_version
            WHERE profile_id = #{profileId} AND revision = #{revision}
            LIMIT 1
            """)
    ProcessingProfileVersionEntity selectRevision(
            @Param("profileId") UUID profileId, @Param("revision") int revision);
}
