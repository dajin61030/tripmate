package com.tripmate.member;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberUserDetailsService implements UserDetailsService {

    private static final String LOGIN_FAILURE_MESSAGE = "이메일 또는 비밀번호를 확인해 주세요.";

    private final MemberMapper memberMapper;

    public MemberUserDetailsService(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String email = MemberService.normalizeEmail(username);
        if (email == null || email.isBlank()) {
            throw new UsernameNotFoundException(LOGIN_FAILURE_MESSAGE);
        }
        Member member = memberMapper.findByEmail(email);
        if (member == null || member.getPassword() == null || member.getPassword().isBlank()) {
            throw new UsernameNotFoundException(LOGIN_FAILURE_MESSAGE);
        }
        return new MemberPrincipal(member);
    }
}
