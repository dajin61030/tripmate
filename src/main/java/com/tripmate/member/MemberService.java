package com.tripmate.member;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
public class MemberService {

    private final MemberMapper memberMapper;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    public MemberService(MemberMapper memberMapper, PasswordEncoder passwordEncoder, Validator validator) {
        this.memberMapper = memberMapper;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
    }

    @Transactional
    Long register(SignupRequest request) {
        Objects.requireNonNull(request, "회원가입 정보가 필요합니다.");
        Set<ConstraintViolation<SignupRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        String email = normalizeEmail(request.getEmail());
        if (memberMapper.findByEmail(email) != null) {
            throw new DuplicateEmailException();
        }

        Member member = new Member();
        member.setEmail(email);
        member.setNickname(request.getNickname());
        member.setPassword(passwordEncoder.encode(request.getPassword()));
        try {
            if (memberMapper.insert(member) != 1 || member.getMemberId() == null) {
                throw new IllegalStateException("회원가입 저장 결과를 확인할 수 없습니다.");
            }
        } catch (DuplicateKeyException exception) {
            throw new DuplicateEmailException(exception);
        }
        return member.getMemberId();
    }

    @Transactional(readOnly = true)
    public boolean isEmailAvailable(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (!validator.validateValue(SignupRequest.class, "email", email).isEmpty()) {
            return false;
        }
        return memberMapper.findByEmail(email) == null;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
