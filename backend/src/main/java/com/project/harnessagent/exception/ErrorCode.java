package com.project.harnessagent.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    VALIDATION_FAILED(40001, HttpStatus.BAD_REQUEST, "参数校验失败"),
    FILE_TYPE_UNSUPPORTED(40002, HttpStatus.BAD_REQUEST, "文件类型不支持"),
    FILE_TOO_LARGE(40003, HttpStatus.BAD_REQUEST, "文件超过大小限制"),
    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED, "未登录或登录已过期"),
    SESSION_INVALID(40102, HttpStatus.UNAUTHORIZED, "会话无效，请重新进入"),
    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "没有权限"),
    NOT_FOUND(40401, HttpStatus.NOT_FOUND, "资源不存在"),
    USER_NOT_FOUND(40402, HttpStatus.NOT_FOUND, "用户不存在"),
    CONFLICT(40901, HttpStatus.CONFLICT, "资源冲突"),
    USERNAME_TAKEN(40902, HttpStatus.CONFLICT, "用户名已存在"),
    FILE_REFERENCED(40903, HttpStatus.CONFLICT, "文件被知识库引用，无法删除"),
    FILE_CONFLICT_ON_RESTORE(40904, HttpStatus.CONFLICT, "同租户已有相同内容的文件"),
    RATE_LIMITED(42901, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    INTERNAL_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "服务内部错误");

    private final int code;
    private final HttpStatus status;
    private final String message;

    ErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
