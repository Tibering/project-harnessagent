package com.project.harnessagent.mapper.processing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.processing.ProcessingProfileEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ProcessingProfileMapper extends BaseMapper<ProcessingProfileEntity> {

    @Select("""
            SELECT * FROM processing_profile
            WHERE tenant_id = #{tenantId} AND code = #{code}
            LIMIT 1
            """)
    ProcessingProfileEntity selectByCode(
            @Param("tenantId") String tenantId, @Param("code") String code);
}
