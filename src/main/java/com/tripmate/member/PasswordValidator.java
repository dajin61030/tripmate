package com.tripmate.member;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class PasswordValidator implements ConstraintValidator<ValidPassword, String> {

    private static final Pattern LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern SPECIAL = Pattern.compile("[!-/:-@\\[-`{-~]");

    @Override
    public boolean isValid(String password, ConstraintValidatorContext context) {
        if (password == null || password.isBlank()) {
            return reject(context, "비밀번호를 입력해 주세요.");
        }
        if (password.codePointCount(0, password.length()) < 8) {
            return reject(context, "비밀번호는 8자 이상으로 입력해 주세요.");
        }
        if (!LETTER.matcher(password).find() || !DIGIT.matcher(password).find()
                || !SPECIAL.matcher(password).find()) {
            return reject(context, "비밀번호에 영문, 숫자, 특수문자(!, @, # 등)를 각각 1개 이상 포함해 주세요.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return reject(context, "비밀번호는 UTF-8 72바이트 이하로 입력해 주세요. 한글과 이모지는 여러 바이트를 사용합니다.");
        }
        return true;
    }

    private boolean reject(ConstraintValidatorContext context, String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
