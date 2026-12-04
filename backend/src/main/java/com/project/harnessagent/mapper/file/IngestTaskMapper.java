package com.project.harnessagent.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.project.harnessagent.entity.file.IngestTaskEntity;
import java.util.UUID;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

public interface IngestTaskMapper extends BaseMapper<IngestTaskEntity> {

    @Delete("DELETE FROM ingest_task WHERE file_id = #{fileId}")
    int hardDeleteByFile(@Param("fileId") UUID fileId);
}
