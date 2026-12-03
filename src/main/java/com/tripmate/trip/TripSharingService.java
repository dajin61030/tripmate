package com.tripmate.trip;

import com.tripmate.trip.ExpenseData.Invite;
import com.tripmate.trip.ExpenseData.JoinRequest;
import com.tripmate.trip.ExpenseData.MemberOption;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class TripSharingService {
    private static final int INVITE_VALIDITY_DAYS = 7;
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TripService trips;
    private final ExpenseMapper mapper;
    private final TransactionTemplate transactions;

    TripSharingService(TripService trips, ExpenseMapper mapper, TransactionTemplate transactions) {
        this.trips = trips;
        this.mapper = mapper;
        this.transactions = transactions;
    }

    Invite activeInvite(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        requireOwner(tripId, memberId);
        return mapper.activeInvite(tripId);
    }

    List<JoinRequest> pendingRequests(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        requireOwner(tripId, memberId);
        return mapper.pendingRequests(tripId);
    }

    List<MemberOption> members(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        return mapper.members(tripId);
    }

    boolean canManage(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        return "OWNER".equals(mapper.role(tripId, memberId));
    }

    boolean createInvite(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        requireOwner(tripId, memberId);
        return Boolean.TRUE.equals(transactions.execute(status -> {
            lockTrip(tripId);
            if (mapper.activeInvite(tripId) != null) return false;
            mapper.deleteInvites(tripId);
            for (int attempt = 1; attempt <= 5; attempt++) {
                try {
                    mapper.createInvite(newCode(), tripId, LocalDateTime.now().plusDays(INVITE_VALIDITY_DAYS));
                    return true;
                } catch (DuplicateKeyException collision) {
                    if (attempt == 5) throw collision;
                }
            }
            throw new IllegalStateException("Could not generate a unique invite code");
        }));
    }

    void deleteInvites(long tripId, long memberId) {
        trips.trip(tripId, memberId);
        requireOwner(tripId, memberId);
        transactions.executeWithoutResult(status -> {
            lockTrip(tripId);
            mapper.deleteInvites(tripId);
        });
    }

    void requestJoin(String code, long memberId) {
        String normalized = code == null ? "" : code.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-HJ-NP-Z2-9]{8}")) throw new ResponseStatusException(HttpStatus.GONE);
        ExpenseMapper.InviteRow found = mapper.inviteByCode(normalized, memberId);
        if (found == null) throw new ResponseStatusException(HttpStatus.GONE);
        transactions.executeWithoutResult(status -> {
            lockTrip(found.tripId());
            ExpenseMapper.InviteRow invite = mapper.inviteByCode(normalized, memberId);
            if (invite == null || invite.tripId() != found.tripId() || invite.revoked() || !invite.unexpired()) {
                throw new ResponseStatusException(HttpStatus.GONE);
            }
            if (invite.alreadyMember() || mapper.createJoinRequest(normalized, memberId) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        });
    }

    void approveRequest(long tripId, long ownerId, String token, long requesterId) {
        trips.trip(tripId, ownerId);
        requireOwner(tripId, ownerId);
        String code = requestCode(token, requesterId);
        transactions.executeWithoutResult(status -> {
            lockTrip(tripId);
            ExpenseMapper.InviteRow invite = mapper.inviteByCode(code, requesterId);
            if (invite == null || invite.tripId() != tripId || invite.revoked() || !invite.unexpired()
                    || invite.alreadyMember() || mapper.resolveJoinRequest(tripId, token) != 1
                    || mapper.acceptInvite(tripId, requesterId) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        });
    }

    void rejectRequest(long tripId, long ownerId, String token, long requesterId) {
        trips.trip(tripId, ownerId);
        requireOwner(tripId, ownerId);
        requestCode(token, requesterId);
        if (mapper.resolveJoinRequest(tripId, token) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private void lockTrip(long tripId) {
        if (mapper.lockTrip(tripId) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static String requestCode(String requestToken, long requesterId) {
        if (requestToken == null || !requestToken.matches("R[A-HJ-NP-Z2-9]{8}-[0-9]+")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        int separator = requestToken.indexOf('-', 1);
        try {
            if (separator < 0 || Long.parseLong(requestToken.substring(separator + 1)) != requesterId) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        } catch (NumberFormatException invalid) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return requestToken.substring(1, 9).toUpperCase(Locale.ROOT);
    }

    private static String newCode() {
        StringBuilder code = new StringBuilder(8);
        for (int i = 0; i < 8; i++) code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        return code.toString();
    }

    private void requireOwner(long tripId, long memberId) {
        if (!"OWNER".equals(mapper.role(tripId, memberId))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
