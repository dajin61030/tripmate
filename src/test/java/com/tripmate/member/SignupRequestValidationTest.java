package com.tripmate.member;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class SignupRequestValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void normalizesEmailAndTrimsNicknameBeforeValidation() {
        SignupRequest request = validRequest();
        request.setEmail("  USer@EXAMPLE.COM  ");
        request.setNickname("  여행친구  ");

        assertThat(request.getEmail()).isEqualTo("user@example.com");
        assertThat(request.getNickname()).isEqualTo("여행친구");
        assertThat(validator.validate(request)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not-an-email", "user@", "@example.com"})
    void rejectsMissingAndMalformedEmail(String email) {
        SignupRequest request = validRequest();
        request.setEmail(email);

        assertInvalidProperty(request, "email");
    }

    @Test
    void rejectsEmailLongerThanOneHundredCharacters() {
        SignupRequest request = validRequest();
        request.setEmail("a".repeat(50) + "@" + "b".repeat(46) + ".com");

        assertThat(request.getEmail()).hasSize(101);
        assertInvalidProperty(request, "email");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "abcdefghijklmnopqrstu"})
    void rejectsMissingOrOverlongNickname(String nickname) {
        SignupRequest request = validRequest();
        request.setNickname(nickname);

        assertInvalidProperty(request, "nickname");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "        ", "Ab1!xyz", "abcdefgh!", "12345678!", "Password1",
            "Password\u0661!", "가나다라마바사1!", "Password1\u3002"
    })
    void rejectsPasswordsWithoutRequiredLengthOrAsciiCharacterGroups(String password) {
        SignupRequest request = validRequest();
        request.setPassword(password);
        request.setPasswordConfirm(password);

        assertInvalidProperty(request, "password");
    }

    @Test
    void countsUnicodeCodePointsForTheMinimumLength() {
        SignupRequest request = validRequest();
        String sevenCodePoints = "Aa1!" + "\uD83D\uDE00".repeat(3);
        request.setPassword(sevenCodePoints);
        request.setPasswordConfirm(sevenCodePoints);

        assertThat(sevenCodePoints.length()).isGreaterThanOrEqualTo(8);
        assertInvalidProperty(request, "password");

        String eightCodePoints = sevenCodePoints + "\uD83D\uDE00";
        request.setPassword(eightCodePoints);
        request.setPasswordConfirm(eightCodePoints);

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void acceptsExactlySeventyTwoUtf8BytesButRejectsMore() {
        SignupRequest request = validRequest();
        String boundaryPassword = "Aa1!" + "é".repeat(34);
        request.setPassword(boundaryPassword);
        request.setPasswordConfirm(boundaryPassword);

        assertThat(boundaryPassword.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThat(validator.validate(request)).isEmpty();

        request.setPassword(boundaryPassword + "é");
        request.setPasswordConfirm(boundaryPassword + "é");

        assertInvalidProperty(request, "password");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Different1!", "Password1! "})
    void reportsMissingOrMismatchedConfirmationOnTheConfirmationField(String confirmation) {
        SignupRequest request = validRequest();
        request.setPasswordConfirm(confirmation);

        assertInvalidProperty(request, "passwordConfirm");
    }

    @Test
    void clearsBothPasswordsWhilePreservingNonSecretInput() {
        SignupRequest request = validRequest();

        request.clearPasswords();

        assertThat(request.getPassword()).isNull();
        assertThat(request.getPasswordConfirm()).isNull();
        assertThat(request.getEmail()).isEqualTo("user@example.com");
        assertThat(request.getNickname()).isEqualTo("여행친구");
    }

    private static SignupRequest validRequest() {
        SignupRequest request = new SignupRequest();
        request.setEmail("user@example.com");
        request.setPassword("Password1!");
        request.setPasswordConfirm("Password1!");
        request.setNickname("여행친구");
        return request;
    }

    private static void assertInvalidProperty(SignupRequest request, String property) {
        assertThat(validator.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .contains(property);
    }
}
