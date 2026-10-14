package com.tripmate.member;

public class DuplicateEmailException extends RuntimeException {

    public static final String MESSAGE = "이미 사용 중인 이메일입니다.";

    public DuplicateEmailException() {
        super(MESSAGE);
    }

    public DuplicateEmailException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
