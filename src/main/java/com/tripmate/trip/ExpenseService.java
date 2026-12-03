package com.tripmate.trip;

import com.tripmate.trip.ExpenseData.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ExpenseService {
    private final TripService trips;
    private final ExpenseMapper mapper;
    private final TransactionTemplate transactions;

    ExpenseService(TripService trips, ExpenseMapper mapper, TransactionTemplate transactions) {
        this.trips = trips;
        this.mapper = mapper;
        this.transactions = transactions;
    }

    Page page(long tripId, long memberId) {
        var trip = trips.trip(tripId, memberId);
        List<MemberOption> members = mapper.members(tripId);
        List<Expense> expenses = mapper.expenses(tripId);
        Map<Long, List<Share>> sharesByExpenseId = new LinkedHashMap<>();
        for (Expense expense : expenses) sharesByExpenseId.put(expense.expenseId(), mapper.shares(expense.expenseId()));
        List<CompletedPayment> completed = mapper.completedPayments(tripId);
        List<Balance> balances = balances(tripId, members, expenses, sharesByExpenseId);
        List<SuggestedPayment> suggestions = suggest(balances, members);
        long total = expenses.stream().mapToLong(Expense::amount).sum();
        Map<String, Long> categoryTotals = new LinkedHashMap<>();
        ExpenseData.CATEGORIES.forEach(category -> categoryTotals.put(category, expenses.stream()
                .filter(expense -> category.equals(expense.category())).mapToLong(Expense::amount).sum()));
        return new Page(trip.tripId(), trip.title(), members, expenses, balances, suggestions, completed,
                total, categoryTotals, sharesByExpenseId);
    }

    void add(long tripId, long memberId, LocalDate date, String category, int amount, String storeName,
             String memo, List<Long> participantIds, String splitMode,
             List<Long> shareMemberIds, List<Integer> shareAmounts) {
        trips.trip(tripId, memberId);
        List<MemberOption> members = mapper.members(tripId);
        Set<Long> memberIds = members.stream().map(MemberOption::memberId).collect(java.util.stream.Collectors.toSet());
        if (date == null || date.isAfter(LocalDate.now()) || !ExpenseData.CATEGORIES.contains(category)
                || amount <= 0 || amount > 100_000_000 || !memberIds.contains(memberId)
                || !("equal".equals(splitMode) || "custom".equals(splitMode))) {
            throw new TripFailure("날짜, 경비 종류, 금액을 다시 확인해 주세요.");
        }
        List<Long> participants = participantIds == null || participantIds.isEmpty()
                ? List.of(memberId)
                : participantIds.stream().distinct().sorted().toList();
        if (participants.isEmpty() || !memberIds.containsAll(participants)) {
            throw new TripFailure("여행에 참여 중인 동행자만 나눠 낼 수 있어요.");
        }
        Map<Long, Integer> shares = new LinkedHashMap<>();
        if ("custom".equals(splitMode)) {
            if (shareMemberIds == null || shareAmounts == null || shareMemberIds.size() != shareAmounts.size()) {
                throw new TripFailure("사람별 부담 금액을 다시 확인해 주세요.");
            }
            for (int i = 0; i < shareMemberIds.size(); i++) {
                Long shareMemberId = shareMemberIds.get(i);
                Integer shareAmount = shareAmounts.get(i);
                if (shareMemberId == null || shareAmount == null || !memberIds.contains(shareMemberId)
                        || shareAmount < 0 || shareAmount > amount || shares.putIfAbsent(shareMemberId, shareAmount) != null) {
                    throw new TripFailure("사람별 부담 금액을 다시 확인해 주세요.");
                }
            }
            Set<Long> membersWithShare = shares.entrySet().stream().filter(entry -> entry.getValue() > 0)
                    .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
            long shareTotal = shares.values().stream().mapToLong(Integer::longValue).sum();
            if (!membersWithShare.equals(Set.copyOf(participants)) || shareTotal != amount) {
                throw new TripFailure("선택한 사람들의 부담액 합계를 경비 총액과 같게 입력해 주세요.");
            }
        } else {
            long quotient = amount / participants.size();
            long remainder = amount % participants.size();
            for (int i = 0; i < participants.size(); i++) {
                shares.put(participants.get(i), Math.toIntExact(quotient + (i < remainder ? 1 : 0)));
            }
        }
        String safeStore = trimToNull(storeName, 100);
        String safeMemo = trimToNull(memo, 255);
        transactions.executeWithoutResult(status -> {
            TripMapper.GeneratedKey key = new TripMapper.GeneratedKey();
            mapper.insertExpense(tripId, memberId, date, category, amount, safeStore, safeMemo, key);
            shares.forEach((shareMemberId, shareAmount) -> mapper.insertShare(key.getId(), shareMemberId, shareAmount));
        });
    }

    void delete(long tripId, long memberId, long expenseId) {
        trips.trip(tripId, memberId);
        if (mapper.deleteExpense(tripId, expenseId) != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    void markPaid(long tripId, long memberId, long fromMemberId, long toMemberId, long amount) {
        trips.trip(tripId, memberId);
        Page page = page(tripId, memberId);
        boolean matches = page.suggestions().stream().anyMatch(suggestion -> suggestion.fromMemberId() == fromMemberId
                && suggestion.toMemberId() == toMemberId && suggestion.amount() == amount);
        if (!matches || fromMemberId == toMemberId || amount <= 0) {
            throw new TripFailure("정산 내역이 바뀌었어요. 화면을 새로고침해 주세요.");
        }
        mapper.insertCompletedPayment(tripId, fromMemberId, toMemberId, amount);
    }

    private List<Balance> balances(long tripId, List<MemberOption> members, List<Expense> expenses,
                                   Map<Long, List<Share>> sharesByExpenseId) {
        Map<Long, Long> amounts = new HashMap<>();
        members.forEach(member -> amounts.put(member.memberId(), 0L));
        for (Expense expense : expenses) {
            amounts.computeIfPresent(expense.payerId(), (id, balance) -> balance + expense.amount());
            for (Share share : sharesByExpenseId.getOrDefault(expense.expenseId(), List.of())) {
                amounts.computeIfPresent(share.memberId(), (id, balance) -> balance - share.shareAmount());
            }
        }
        for (ExpenseMapper.Transfer transfer : mapper.completedTransfers(tripId)) {
            amounts.computeIfPresent(transfer.fromMemberId(), (id, balance) -> balance + transfer.amount());
            amounts.computeIfPresent(transfer.toMemberId(), (id, balance) -> balance - transfer.amount());
        }
        return members.stream().map(member -> new Balance(member.memberId(), member.nickname(), amounts.get(member.memberId())))
                .sorted(Comparator.comparingLong(Balance::amount).reversed()).toList();
    }

    private List<SuggestedPayment> suggest(List<Balance> balances, List<MemberOption> members) {
        Map<Long, MemberOption> byId = new HashMap<>();
        members.forEach(member -> byId.put(member.memberId(), member));
        List<MutableBalance> creditors = new ArrayList<>();
        List<MutableBalance> debtors = new ArrayList<>();
        balances.forEach(balance -> {
            if (balance.amount() > 0) creditors.add(new MutableBalance(balance.memberId(), balance.nickname(), balance.amount()));
            if (balance.amount() < 0) debtors.add(new MutableBalance(balance.memberId(), balance.nickname(), -balance.amount()));
        });
        List<SuggestedPayment> result = new ArrayList<>();
        int debtor = 0, creditor = 0;
        while (debtor < debtors.size() && creditor < creditors.size()) {
            MutableBalance from = debtors.get(debtor), to = creditors.get(creditor);
            long amount = Math.min(from.amount, to.amount);
            MemberOption sender = byId.get(from.memberId), receiver = byId.get(to.memberId);
            result.add(new SuggestedPayment(from.memberId, from.nickname, to.memberId, to.nickname, amount,
                    safeUrl(sender.kakaopayLink()), safeAccount(sender.settlementAccount()),
                    safeUrl(receiver.kakaopayLink()), safeAccount(receiver.settlementAccount())));
            from.amount -= amount;
            to.amount -= amount;
            if (from.amount == 0) debtor++;
            if (to.amount == 0) creditor++;
        }
        return List.copyOf(result);
    }

    private static String trimToNull(String value, int maxLength) {
        if (value == null || value.isBlank()) return null;
        String trimmed = value.strip();
        if (trimmed.length() > maxLength) throw new TripFailure("입력 내용이 너무 길어요.");
        return trimmed;
    }

    private static String safeUrl(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            var uri = java.net.URI.create(value.strip());
            String scheme = uri.getScheme();
            return uri.isAbsolute() && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    ? uri.toASCIIString() : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String safeAccount(String value) {
        if (value == null || value.isBlank() || value.strip().startsWith("https://")) return null;
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3) return null;
        return parts[0] + " · " + parts[1] + " · " + parts[2];
    }

    private static final class MutableBalance {
        private final long memberId;
        private final String nickname;
        private long amount;
        private MutableBalance(long memberId, String nickname, long amount) {
            this.memberId = memberId;
            this.nickname = nickname;
            this.amount = amount;
        }
    }

    public record Page(long tripId, String tripTitle, List<MemberOption> members, List<Expense> expenses,
                List<Balance> balances, List<SuggestedPayment> suggestions, List<CompletedPayment> completed,
                long total, Map<String, Long> categoryTotals, Map<Long, List<Share>> sharesByExpenseId) {}
}
