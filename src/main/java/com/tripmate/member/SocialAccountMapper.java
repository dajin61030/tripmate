package com.tripmate.member;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SocialAccountMapper {

    SocialAccount findMemberByIdentity(@Param("provider") String provider,
                                       @Param("providerUserId") String providerUserId);

    int insert(@Param("memberId") Long memberId, @Param("provider") String provider,
               @Param("providerUserId") String providerUserId);
}
