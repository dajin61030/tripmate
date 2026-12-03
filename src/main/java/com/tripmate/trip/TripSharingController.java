package com.tripmate.trip;

import com.tripmate.member.MemberPrincipal;
import java.time.format.DateTimeFormatter;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/trips")
class TripSharingController {
    private static final DateTimeFormatter INVITE_EXPIRY_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
    private final TripSharingService sharing;
    private final TripService trips;

    TripSharingController(TripSharingService sharing, TripService trips) {
        this.sharing = sharing;
        this.trips = trips;
    }

    @GetMapping("/{tripId}/members")
    String members(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId, Model model) {
        model.addAttribute("trip", trips.trip(tripId, member.getMemberId()));
        model.addAttribute("members", sharing.members(tripId, member.getMemberId()));
        boolean owner = sharing.canManage(tripId, member.getMemberId());
        model.addAttribute("owner", owner);
        var invite = owner ? sharing.activeInvite(tripId, member.getMemberId()) : null;
        if (invite != null) {
            model.addAttribute("inviteCode", invite.code());
            model.addAttribute("inviteExpiry", invite.expiresAt().format(INVITE_EXPIRY_FORMAT));
        }
        model.addAttribute("joinRequests", owner ? sharing.pendingRequests(tripId, member.getMemberId()) : java.util.List.of());
        return "trip-members";
    }

    @PostMapping("/{tripId}/members/invites")
    String createInvite(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                        RedirectAttributes redirect) {
        try {
            if (sharing.createInvite(tripId, member.getMemberId())) {
                redirect.addFlashAttribute("conversionEvent", "trip_invite_created");
            }
        } catch (ResponseStatusException denied) {
            throw denied;
        } catch (DataAccessException failure) {
            redirect.addFlashAttribute("error", "초대 코드를 만들지 못했어요. 다시 시도해 주세요.");
        }
        return "redirect:/trips/" + tripId + "/members";
    }

    @PostMapping("/{tripId}/members/invites/delete")
    String deleteInvites(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                         RedirectAttributes redirect) {
        sharing.deleteInvites(tripId, member.getMemberId());
        redirect.addFlashAttribute("notice", "초대 코드와 해당 여행의 참여 요청 기록을 삭제했어요.");
        return "redirect:/trips/" + tripId + "/members";
    }

    @GetMapping("/join")
    String joinForm() {
        return "trip-join";
    }

    @PostMapping("/join")
    String requestJoin(@AuthenticationPrincipal MemberPrincipal member, @RequestParam String code,
                       RedirectAttributes redirect) {
        try {
            sharing.requestJoin(code, member.getMemberId());
            redirect.addFlashAttribute("notice", "참여 요청을 보냈어요. 방장이 승인하면 여행에 합류해요.");
        } catch (ResponseStatusException invalid) {
            String message = invalid.getStatusCode().value() == 409
                    ? "이미 여행 멤버이거나 참여 요청을 보낸 상태예요."
                    : "사용할 수 없는 초대 코드예요. 코드를 다시 확인해 주세요.";
            redirect.addFlashAttribute("error", message);
        } catch (DuplicateKeyException duplicate) {
            redirect.addFlashAttribute("error", "이미 참여 요청을 보냈어요. 방장 승인을 기다려 주세요.");
        } catch (DataAccessException failure) {
            redirect.addFlashAttribute("error", "참여 요청을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        return "redirect:/trips/join";
    }

    @PostMapping("/{tripId}/members/requests/{token}/{requesterId}/approve")
    String approveRequest(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                          @PathVariable String token, @PathVariable long requesterId, RedirectAttributes redirect) {
        sharing.approveRequest(tripId, member.getMemberId(), token, requesterId);
        redirect.addFlashAttribute("notice", "참여 요청을 승인했어요.");
        redirect.addFlashAttribute("conversionEvent", "trip_invite_accepted");
        return "redirect:/trips/" + tripId + "/members";
    }

    @PostMapping("/{tripId}/members/requests/{token}/{requesterId}/reject")
    String rejectRequest(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                         @PathVariable String token, @PathVariable long requesterId, RedirectAttributes redirect) {
        sharing.rejectRequest(tripId, member.getMemberId(), token, requesterId);
        redirect.addFlashAttribute("notice", "참여 요청을 거절했어요.");
        return "redirect:/trips/" + tripId + "/members";
    }
}
