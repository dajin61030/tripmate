package com.tripmate.member;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberMapper {

    Member findByEmail(@Param("email") String email);

    int insert(Member member);
}
