package com.tripmate.member;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberPasswordEncoderTest {

    private final MemberPasswordEncoder passwordEncoder = new MemberPasswordEncoder();

    @ParameterizedTest
    @MethodSource("passwordsAtTheByteLimit")
    void authenticatesTheFullPasswordAtSeventyTwoBytesAndRejectsAnAppendedSuffix(String password) {
        assertThat(password.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        String hash = passwordEncoder.encode(password);

        assertThat(passwordEncoder.matches(password, hash)).isTrue();
        assertThat(passwordEncoder.matches(password + "x", hash)).isFalse();
        assertThat(passwordEncoder.matches(password + "한", hash)).isFalse();
        assertThat(passwordEncoder.matches("Z" + password.substring(1), hash)).isFalse();
        assertThatThrownBy(() -> passwordEncoder.encode(password + "x"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("72바이트");
    }

    @Test
    void rejectsNullPasswordsForAuthenticationAndEncoding() {
        assertThat(passwordEncoder.matches(null, "unused-hash")).isFalse();
        assertThatThrownBy(() -> passwordEncoder.encode(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Stream<String> passwordsAtTheByteLimit() {
        return Stream.of(
                "Aa1!" + "a".repeat(68),
                "Aa1!" + "가".repeat(22) + "bb",
                "Aa1!" + "\uD83D\uDE00".repeat(17)
        );
    }
}
