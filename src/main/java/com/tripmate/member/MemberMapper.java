package com.tripmate.member;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberMapper {

    Member findByEmail(@Param("email") String email);

    Member findById(@Param("memberId") long memberId);

    int updatePaymentLinks(@Param("memberId") long memberId, @Param("kakaopayLink") String kakaopayLink,
                           @Param("settlementAccount") String settlementAccount);

    int insert(Member member);
}
