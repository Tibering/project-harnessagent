package com.project.harnessagent.service.file;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** 统一按 Asia/Shanghai 输出到分钟，和前端既有展示格式一致。 */
public final class FileTimes {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private FileTimes() {
    }

    public static String format(OffsetDateTime time) {
        return time == null ? null : time.atZoneSameInstant(ZONE).format(FORMATTER);
    }
}
