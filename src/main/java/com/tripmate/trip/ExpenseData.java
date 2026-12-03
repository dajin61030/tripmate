package com.tripmate.trip;

import java.time.LocalDate;
import java.util.List;

public final class ExpenseData {
    static final List<String> CATEGORIES = List.of("식비", "교통", "숙박", "관광", "쇼핑", "기타");

    private ExpenseData() {}

    public record MemberOption(long memberId, String nickname, String kakaopayLink, String settlementAccount) {}

    public record Expense(long expenseId, LocalDate spentDate, String category, int amount, String storeName,
                   String memo, long payerId, String payerName) {}

    public record Share(long memberId, String nickname, int shareAmount) {}

    public record ExpenseDetail(Expense expense, List<Share> shares) {}

    public record Balance(long memberId, String nickname, long amount) {}

    public record SuggestedPayment(long fromMemberId, String fromNickname, long toMemberId, String toNickname,
                            long amount, String fromKakaopayLink, String fromSettlementAccount,
                            String toKakaopayLink, String toSettlementAccount) {}

    public record CompletedPayment(long settlementId, String fromNickname, String toNickname, int amount,
                            java.time.LocalDateTime doneAt) {}

    public record Invite(String code, java.time.LocalDateTime expiresAt) {}

    public record JoinRequest(String inviteToken, long memberId, String nickname) {}
}
