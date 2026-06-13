package com.papermind.common.result;

import java.time.Instant;

public record Result<T>(
        int code,
        String message,
        T data,
        Instant timestamp
) {

    private static final int SUCCESS_CODE = 200;

    public static <T> Result<T> success() {
        return success(null);
    }

    public static <T> Result<T> success(T data) {
        return new Result<>(SUCCESS_CODE, "success", data, Instant.now());
    }

    public static <T> Result<T> failure(int code, String message) {
        return new Result<>(code, message, null, Instant.now());
    }
}
