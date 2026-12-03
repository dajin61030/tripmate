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
import java.net.URI;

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

    @Transactional(readOnly = true)
    public Member findById(long memberId) {
        return memberMapper.findById(memberId);
    }

    @Transactional
    public void updatePaymentLinks(long memberId, String kakaopayLink, String bank, String accountNumber, String accountHolder) {
        String kakao = paymentLink(kakaopayLink);
        String account = settlementAccount(bank, accountNumber, accountHolder);
        if (memberMapper.updatePaymentLinks(memberId, kakao, account) != 1) {
            throw new IllegalStateException("회원 결제 정보를 찾을 수 없습니다.");
        }
    }

    private static String settlementAccount(String bank, String accountNumber, String accountHolder) {
        String cleanBank = bank == null ? "" : bank.strip();
        String cleanNumber = accountNumber == null ? "" : accountNumber.strip();
        String cleanHolder = accountHolder == null ? "" : accountHolder.strip();
        if (cleanBank.isEmpty() && cleanNumber.isEmpty() && cleanHolder.isEmpty()) return null;
        if (cleanBank.isEmpty() || cleanNumber.isEmpty() || cleanHolder.isEmpty()) {
            throw new IllegalArgumentException("은행명, 계좌번호, 예금주를 모두 입력해 주세요.");
        }
        if (cleanBank.length() > 60 || cleanNumber.length() > 60 || cleanHolder.length() > 80
                || cleanBank.contains("|") || cleanNumber.contains("|") || cleanHolder.contains("|")) {
            throw new IllegalArgumentException("계좌 정보를 확인해 주세요. 각 항목의 입력 길이를 초과했어요.");
        }
        String value = cleanBank + "|" + cleanNumber + "|" + cleanHolder;
        if (value.length() > 255) throw new IllegalArgumentException("입력한 계좌 정보가 너무 길어요.");
        return value;
    }

    private static String paymentLink(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.strip();
        if (value.length() > 255) throw new IllegalArgumentException("송금 링크는 255자 이내로 입력해 주세요.");
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalArgumentException("송금 링크에는 https 주소를 입력해 주세요.");
            }
            return uri.toASCIIString();
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("올바른 https 송금 링크를 입력해 주세요.");
        }
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
