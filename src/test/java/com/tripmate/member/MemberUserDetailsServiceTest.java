package com.tripmate.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberUserDetailsServiceTest {

    @Mock
    private MemberMapper memberMapper;

    private MemberUserDetailsService userDetailsService;

    @BeforeEach
    void createService() {
        userDetailsService = new MemberUserDetailsService(memberMapper);
    }

    @Test
    void loadsTheLocalMemberUsingANormalizedEmailAndUserAuthority() {
        Member member = memberWithPassword("encoded-password");
        when(memberMapper.findByEmail("user@example.com")).thenReturn(member);

        UserDetails details = userDetailsService.loadUserByUsername("  USER@EXAMPLE.COM  ");

        verify(memberMapper).findByEmail("user@example.com");
        assertThat(details).isInstanceOf(MemberPrincipal.class);
        assertThat(details.getUsername()).isEqualTo("user@example.com");
        assertThat(details.getPassword()).isEqualTo("encoded-password");
        assertThat(details.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_USER");
    }

    @Test
    void rejectsAnUnknownEmail() {
        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("missing@example.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsSocialOnlyMembersWithoutALocalPassword(String password) {
        when(memberMapper.findByEmail("user@example.com"))
                .thenReturn(memberWithPassword(password));

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("user@example.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void usesTheSameFailureMessageForUnknownAndSocialOnlyMembers() {
        when(memberMapper.findByEmail("missing@example.com")).thenReturn(null);
        when(memberMapper.findByEmail("social@example.com"))
                .thenReturn(memberWithPassword(null));
        String unknownMessage = failureMessageFor("missing@example.com");

        assertThat(failureMessageFor("social@example.com")).isEqualTo(unknownMessage);
    }

    @Test
    void erasesThePasswordFromTheAuthenticatedPrincipal() {
        MemberPrincipal principal = new MemberPrincipal(memberWithPassword("encoded-password"));

        principal.eraseCredentials();

        assertThat(principal.getPassword()).isNull();
        assertThat(principal.getUsername()).isEqualTo("user@example.com");
        assertThat(principal.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_USER");
    }

    @Test
    void neverPersistsThePasswordWhenTheSessionPrincipalIsSerialized() throws Exception {
        MemberPrincipal principal = new MemberPrincipal(memberWithPassword("encoded-password"));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(principal);
        }

        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            MemberPrincipal restored = (MemberPrincipal) input.readObject();
            assertThat(restored.getPassword()).isNull();
            assertThat(restored.getMemberId()).isEqualTo(42L);
            assertThat(restored.getNickname()).isEqualTo("여행친구");
            assertThat(restored.getUsername()).isEqualTo("user@example.com");
        }
    }

    private String failureMessageFor(String email) {
        try {
            userDetailsService.loadUserByUsername(email);
            throw new AssertionError("Expected a rejected login for " + email);
        } catch (UsernameNotFoundException exception) {
            return exception.getMessage();
        }
    }

    private static Member memberWithPassword(String password) {
        Member member = new Member();
        member.setMemberId(42L);
        member.setEmail("user@example.com");
        member.setPassword(password);
        member.setNickname("여행친구");
        return member;
    }
}
