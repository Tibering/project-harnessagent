package com.project.harnessagent.mapper.processing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.processing.ProcessingOcrCacheEntity;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ProcessingOcrCacheMapper extends BaseMapper<ProcessingOcrCacheEntity> {

    @Select("""
            SELECT * FROM processing_ocr_cache
            WHERE file_id = #{fileId} AND page_no = #{pageNo}
              AND content_hash = #{contentHash} AND render_key = #{renderKey}
            LIMIT 1
            """)
    ProcessingOcrCacheEntity selectCached(
            @Param("fileId") UUID fileId,
            @Param("pageNo") int pageNo,
            @Param("contentHash") String contentHash,
            @Param("renderKey") String renderKey);
}
