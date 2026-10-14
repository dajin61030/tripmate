package com.tripmate.member;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/** Loads only this test configuration: application properties and external data sources are never imported. */
@SpringJUnitConfig(OAuth2SocialAccountPersistenceTest.H2Configuration.class)
class OAuth2SocialAccountPersistenceTest {

    private static final String JDBC_URL = "jdbc:h2:mem:tripmate-oauth2-persistence;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";

    @Autowired DataSource dataSource;
    @Autowired OAuth2SocialAccountService service;
    @MockitoSpyBean SocialAccountMapper socialAccountMapper;
    private JdbcTemplate jdbc;

    @BeforeEach
    void initializeOnlyTheIsolatedH2Database() {
        assertThat(dataSource).isInstanceOf(DriverManagerDataSource.class);
        assertThat(((DriverManagerDataSource) dataSource).getUrl()).isEqualTo(JDBC_URL);
        reset(socialAccountMapper);
        new ResourceDatabasePopulator(new ClassPathResource("auth-test-schema.sql")).execute(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM social_account");
        jdbc.update("DELETE FROM member");
    }

    @Test
    void firstLoginCommitsBothRecordsAndRepeatedIdentityPreservesTheOriginalProfile() {
        Member first = service.findOrRegister("kakao", "123", "  첫 닉네임  ");
        Member repeated = service.findOrRegister("kakao", "123", "새 닉네임");

        assertThat(first.getMemberId()).isNotNull().isEqualTo(repeated.getMemberId());
        assertThat(repeated.getEmail()).isNull();
        assertThat(repeated.getPassword()).isNull();
        assertThat(repeated.getNickname()).isEqualTo("첫 닉네임");
        assertThat(count("member")).isEqualTo(1);
        assertThat(count("social_account")).isEqualTo(1);
    }

    @Test
    void theSameRawIdAtDifferentProvidersCreatesIndependentMembers() {
        Member kakao = service.findOrRegister("kakao", "123", "카카오");
        Member naver = service.findOrRegister("naver", "123", "네이버");

        assertThat(kakao.getMemberId()).isNotEqualTo(naver.getMemberId());
        assertThat(count("member")).isEqualTo(2);
        assertThat(count("social_account")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE email IS NULL AND password IS NULL", Long.class))
                .isEqualTo(2L);
    }

    @Test
    void naverIdentityIsStoredExactlyIncludingBase64Characters() {
        Member member = service.findOrRegister("naver", "Ab+/=Case", "네이버");
        SocialAccount stored = socialAccountMapper.findMemberByIdentity("naver", "Ab+/=Case");

        assertThat(stored.getProviderUserId()).isEqualTo("Ab+/=Case");
        assertThat(stored.getMember().getMemberId()).isEqualTo(member.getMemberId());
    }

    @Test
    void aLinkConflictRollsBackTheMemberInsertedEarlierInTheTransaction() {
        doThrow(new DuplicateKeyException("test-only unique identity conflict"))
                .when(socialAccountMapper).insert(anyLong(), eq("naver"), eq("conflict-id"));

        assertThatThrownBy(() -> service.findOrRegister("naver", "conflict-id", "등록 실패"))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        failure -> assertThat(failure.getError().getErrorCode()).isEqualTo("social_registration_conflict"));

        assertThat(count("member")).isZero();
        assertThat(count("social_account")).isZero();
    }

    @Test
    void existingEmailMembersAreNeverLinkedOrModified() {
        jdbc.update("INSERT INTO member (email, password, nickname) VALUES (?, ?, ?)",
                "existing@example.com", "existing-test-hash", "기존 회원");

        service.findOrRegister("naver", "new-identity", "새 회원");

        assertThat(count("member")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT password FROM member WHERE email = ?", String.class,
                "existing@example.com")).isEqualTo("existing-test-hash");
        assertThat(socialAccountMapper.findMemberByIdentity("naver", "new-identity").getMember().getEmail()).isNull();
    }

    private long count(String table) {
        return switch (table) {
            case "member" -> jdbc.queryForObject("SELECT COUNT(*) FROM member", Long.class);
            case "social_account" -> jdbc.queryForObject("SELECT COUNT(*) FROM social_account", Long.class);
            default -> throw new IllegalArgumentException("Unexpected test table");
        };
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @MapperScan(basePackageClasses = MemberMapper.class, annotationClass = Mapper.class)
    static class H2Configuration {

        @Bean
        DataSource dataSource() {
            DriverManagerDataSource source = new DriverManagerDataSource();
            source.setDriverClassName("org.h2.Driver");
            source.setUrl(JDBC_URL);
            source.setUsername("sa");
            source.setPassword("");
            return source;
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setMapperLocations(new ClassPathResource("mapper/member/MemberMapper.xml"),
                    new ClassPathResource("mapper/member/SocialAccountMapper.xml"));
            return factory.getObject();
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        OAuth2SocialAccountService accountService(MemberMapper memberMapper, SocialAccountMapper socialAccountMapper) {
            return new OAuth2SocialAccountService(memberMapper, socialAccountMapper);
        }
    }
}
