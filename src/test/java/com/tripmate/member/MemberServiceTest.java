package com.tripmate.member;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @Mock
    private MemberMapper memberMapper;

    @Mock
    private PasswordEncoder passwordEncoder;

    private MemberService memberService;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @BeforeEach
    void createService() {
        memberService = new MemberService(memberMapper, passwordEncoder, validator);
    }

    @Test
    void registersNormalizedEmailWithOnlyAnEncodedPasswordAndReturnsGeneratedId() {
        SignupRequest request = validRequest();
        request.setEmail("  USer@EXAMPLE.COM  ");
        when(passwordEncoder.encode("Password1!")).thenReturn("encoded-password");
        when(memberMapper.insert(any(Member.class))).thenAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            member.setMemberId(42L);
            return 1;
        });

        Long memberId = memberService.register(request);

        ArgumentCaptor<Member> insertedMember = ArgumentCaptor.forClass(Member.class);
        verify(memberMapper).findByEmail("user@example.com");
        verify(passwordEncoder).encode("Password1!");
        verify(memberMapper).insert(insertedMember.capture());
        assertThat(memberId).isEqualTo(42L);
        assertThat(insertedMember.getValue().getEmail()).isEqualTo("user@example.com");
        assertThat(insertedMember.getValue().getNickname()).isEqualTo("여행친구");
        assertThat(insertedMember.getValue().getPassword()).isEqualTo("encoded-password");
    }

    @Test
    void rejectsInvalidRequestsBeforeDatabaseLookupOrPasswordEncoding() {
        SignupRequest request = validRequest();
        request.setPassword("weak");
        request.setPasswordConfirm("weak");

        assertThatThrownBy(() -> memberService.register(request))
                .isInstanceOf(ConstraintViolationException.class);

        verifyNoInteractions(memberMapper, passwordEncoder);
    }

    @Test
    void rejectsMismatchedConfirmationWhenCalledWithoutAController() {
        SignupRequest request = validRequest();
        request.setPasswordConfirm("Different1!");

        assertThatThrownBy(() -> memberService.register(request))
                .isInstanceOf(ConstraintViolationException.class);

        verifyNoInteractions(memberMapper, passwordEncoder);
    }

    @Test
    void rejectsAnExistingEmailBeforeEncodingOrInserting() {
        when(memberMapper.findByEmail("user@example.com")).thenReturn(new Member());

        assertThatThrownBy(() -> memberService.register(validRequest()))
                .isInstanceOf(DuplicateEmailException.class)
                .hasMessage(DuplicateEmailException.MESSAGE);

        verifyNoInteractions(passwordEncoder);
        verify(memberMapper, never()).insert(any(Member.class));
    }

    @Test
    void translatesADuplicateKeyFromAConcurrentRegistration() {
        when(passwordEncoder.encode("Password1!")).thenReturn("encoded-password");
        when(memberMapper.insert(any(Member.class)))
                .thenThrow(new DuplicateKeyException("Concurrent insert won the email constraint"));

        assertThatThrownBy(() -> memberService.register(validRequest()))
                .isInstanceOf(DuplicateEmailException.class)
                .hasMessage(DuplicateEmailException.MESSAGE);

        verify(memberMapper).findByEmail("user@example.com");
        verify(memberMapper).insert(any(Member.class));
    }

    @Test
    void checksAvailabilityUsingNormalizedEmail() {
        when(memberMapper.findByEmail("taken@example.com")).thenReturn(new Member());

        assertThat(memberService.isEmailAvailable("  TAKEN@EXAMPLE.COM  ")).isFalse();
        assertThat(memberService.isEmailAvailable("  NEW@EXAMPLE.COM  ")).isTrue();

        verify(memberMapper).findByEmail("taken@example.com");
        verify(memberMapper).findByEmail("new@example.com");
    }

    @Test
    void rejectsInvalidAvailabilityInputWithoutQueryingTheDatabase() {
        assertThat(memberService.isEmailAvailable(null)).isFalse();
        assertThat(memberService.isEmailAvailable("   ")).isFalse();
        assertThat(memberService.isEmailAvailable("not-an-email")).isFalse();

        verifyNoInteractions(memberMapper);
    }

    @Test
    void normalizesEmailWithoutFailingForNull() {
        assertThat(MemberService.normalizeEmail("  USER@EXAMPLE.COM  "))
                .isEqualTo("user@example.com");
        assertThat(MemberService.normalizeEmail(null)).isNull();
    }

    private static SignupRequest validRequest() {
        SignupRequest request = new SignupRequest();
        request.setEmail("user@example.com");
        request.setPassword("Password1!");
        request.setPasswordConfirm("Password1!");
        request.setNickname("여행친구");
        return request;
    }
}
