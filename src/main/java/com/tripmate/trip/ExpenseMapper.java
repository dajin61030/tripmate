package com.tripmate.trip;

import com.tripmate.trip.ExpenseData.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ExpenseMapper {
    @Select("""
            SELECT m.member_id, m.nickname, m.kakaopay_link, m.toss_link AS settlement_account
            FROM trip_member tm JOIN member m ON m.member_id = tm.member_id
            WHERE tm.trip_id = #{tripId} ORDER BY (tm.role = 'OWNER') DESC, tm.joined_at, m.member_id
            """)
    List<MemberOption> members(long tripId);

    @Select("SELECT role FROM trip_member WHERE trip_id = #{tripId} AND member_id = #{memberId}")
    String role(@Param("tripId") long tripId, @Param("memberId") long memberId);

    @Select("""
            SELECT e.expense_id, e.spent_date, e.category, e.amount, e.store_name, e.memo,
                   e.payer_id, m.nickname AS payer_name
            FROM expense e JOIN member m ON m.member_id = e.payer_id
            WHERE e.trip_id = #{tripId} ORDER BY e.spent_date DESC, e.expense_id DESC
            """)
    List<Expense> expenses(long tripId);

    @Select("""
            SELECT es.member_id, m.nickname, es.share_amount
            FROM expense_share es JOIN member m ON m.member_id = es.member_id
            WHERE es.expense_id = #{expenseId} ORDER BY es.member_id
            """)
    List<Share> shares(long expenseId);

    @Insert("""
            INSERT INTO expense (trip_id, payer_id, spent_date, category, amount, store_name, memo)
            VALUES (#{tripId}, #{payerId}, #{spentDate}, #{category}, #{amount}, #{storeName}, #{memo})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "key.id")
    void insertExpense(@Param("tripId") long tripId, @Param("payerId") long payerId,
                       @Param("spentDate") LocalDate spentDate, @Param("category") String category,
                       @Param("amount") int amount, @Param("storeName") String storeName,
                       @Param("memo") String memo, @Param("key") TripMapper.GeneratedKey key);

    @Insert("INSERT INTO expense_share (expense_id, member_id, share_amount) VALUES (#{expenseId}, #{memberId}, #{amount})")
    void insertShare(@Param("expenseId") long expenseId, @Param("memberId") long memberId,
                     @Param("amount") int amount);

    @Delete("DELETE FROM expense WHERE expense_id = #{expenseId} AND trip_id = #{tripId}")
    int deleteExpense(@Param("tripId") long tripId, @Param("expenseId") long expenseId);

    @Insert("""
            INSERT INTO settlement (trip_id, from_member_id, to_member_id, amount, is_done, done_at)
            VALUES (#{tripId}, #{fromId}, #{toId}, #{amount}, TRUE, CURRENT_TIMESTAMP)
            """)
    void insertCompletedPayment(@Param("tripId") long tripId, @Param("fromId") long fromId,
                                @Param("toId") long toId, @Param("amount") long amount);

    @Select("""
            SELECT s.settlement_id, fm.nickname AS from_nickname, tm.nickname AS to_nickname,
                   s.amount, s.done_at
            FROM settlement s
            JOIN member fm ON fm.member_id = s.from_member_id
            JOIN member tm ON tm.member_id = s.to_member_id
            WHERE s.trip_id = #{tripId} AND s.is_done = TRUE
            ORDER BY s.done_at DESC, s.settlement_id DESC
            """)
    List<CompletedPayment> completedPayments(long tripId);

    @Select("""
            SELECT s.from_member_id, s.to_member_id, s.amount
            FROM settlement s WHERE s.trip_id = #{tripId} AND s.is_done = TRUE
            """)
    List<Transfer> completedTransfers(long tripId);

    @Insert("INSERT INTO trip_invite (token, trip_id, expires_at) VALUES (#{code}, #{tripId}, #{expiresAt})")
    void createInvite(@Param("code") String code, @Param("tripId") long tripId,
                      @Param("expiresAt") LocalDateTime expiresAt);

    @Select("SELECT trip_id FROM trip WHERE trip_id = #{tripId} FOR UPDATE")
    Long lockTrip(long tripId);

    @Select("""
            SELECT TRIM(token) AS code, expires_at
            FROM trip_invite
            WHERE trip_id = #{tripId} AND TRIM(token) REGEXP '^[A-HJ-NP-Z2-9]{8}$'
              AND revoked = FALSE AND expires_at > CURRENT_TIMESTAMP
            ORDER BY expires_at DESC, token LIMIT 1
            """)
    Invite activeInvite(long tripId);

    @Delete("DELETE FROM trip_invite WHERE trip_id = #{tripId}")
    int deleteInvites(long tripId);

    @Select("""
            SELECT TRIM(i.token) AS token, i.trip_id, t.title AS trip_title, i.revoked,
                   (i.expires_at > CURRENT_TIMESTAMP) AS unexpired,
                   EXISTS (SELECT 1 FROM trip_member tm WHERE tm.trip_id = i.trip_id AND tm.member_id = #{memberId}) AS already_member
            FROM trip_invite i JOIN trip t ON t.trip_id = i.trip_id
            WHERE TRIM(i.token) = #{code} AND CHAR_LENGTH(TRIM(i.token)) = 8
            """)
    InviteRow inviteByCode(@Param("code") String code, @Param("memberId") long memberId);

    @Insert("INSERT INTO trip_invite (token, trip_id, expires_at) SELECT CONCAT('R', TRIM(token), '-', #{memberId}), trip_id, expires_at FROM trip_invite WHERE TRIM(token) = #{code} AND CHAR_LENGTH(TRIM(token)) = 8 AND revoked = FALSE AND expires_at > CURRENT_TIMESTAMP")
    int createJoinRequest(@Param("code") String code, @Param("memberId") long memberId);

    @Select("""
            SELECT TRIM(r.token) AS invite_token,
                   CAST(CASE WHEN TRIM(r.token) REGEXP '^R[A-HJ-NP-Z2-9]{8}-[0-9]{1,19}$'
                        THEN SUBSTRING(TRIM(r.token), 11) END AS DECIMAL(19, 0)) AS member_id,
                   m.nickname
            FROM trip_invite r
            JOIN trip_invite i ON TRIM(i.token) = SUBSTRING(TRIM(r.token), 2, 8)
                AND i.trip_id = r.trip_id AND i.revoked = FALSE AND i.expires_at > CURRENT_TIMESTAMP
            JOIN member m ON m.member_id = CAST(CASE WHEN TRIM(r.token) REGEXP '^R[A-HJ-NP-Z2-9]{8}-[0-9]{1,19}$'
                        THEN SUBSTRING(TRIM(r.token), 11) END AS DECIMAL(19, 0))
            WHERE r.trip_id = #{tripId} AND r.revoked = FALSE
              AND TRIM(r.token) REGEXP '^R[A-HJ-NP-Z2-9]{8}-[0-9]+$'
            ORDER BY r.expires_at DESC
            """)
    List<JoinRequest> pendingRequests(long tripId);

    @Update("UPDATE trip_invite SET revoked = TRUE WHERE trip_id = #{tripId} AND TRIM(token) = #{token} AND revoked = FALSE")
    int resolveJoinRequest(@Param("tripId") long tripId, @Param("token") String token);

    @Insert("INSERT IGNORE INTO trip_member (trip_id, member_id, role) VALUES (#{tripId}, #{memberId}, 'EDITOR')")
    int acceptInvite(@Param("tripId") long tripId, @Param("memberId") long memberId);

    record Transfer(long fromMemberId, long toMemberId, long amount) {}
    record InviteRow(String token, long tripId, String tripTitle, boolean revoked,
                     boolean unexpired, boolean alreadyMember) {}
}
