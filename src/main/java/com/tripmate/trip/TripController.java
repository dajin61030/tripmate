package com.tripmate.trip;

import com.tripmate.member.MemberPrincipal;
import com.tripmate.trip.TripData.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/trips")
class TripController {
    private static final Logger log = LoggerFactory.getLogger(TripController.class);
    private static final String PENDING_PLAN_B = TripController.class.getName() + ".preview";
    private final TripService service;

    TripController(TripService service) {
        this.service = service;
    }

    @GetMapping
    String index(@AuthenticationPrincipal MemberPrincipal member, Model model) {
        model.addAttribute("trips", service.trips(member.getMemberId()));
        return "trip-list";
    }

    @GetMapping("/new")
    String form(Model model) {
        model.addAttribute("tripForm", new Form());
        return "trip-form";
    }

    @PostMapping
    String create(@AuthenticationPrincipal MemberPrincipal member, @Valid @ModelAttribute("tripForm") Form form,
                  BindingResult errors, Model model) {
        if (errors.hasErrors()) return "trip-form";
        try {
            return "redirect:/trips/" + service.create(member.getMemberId(), form);
        } catch (TripFailure failure) {
            model.addAttribute("tripError", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to save generated itinerary", failure);
            model.addAttribute("tripError", "여행 일정을 저장하지 못했어요. 다시 시도해 주세요.");
        }
        return "trip-form";
    }

    @GetMapping("/{tripId}")
    String detail(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                  @RequestParam(required = false) Long dayId, @RequestParam(required = false) String previewToken,
                  HttpSession session, Model model) {
        Trip trip = service.trip(tripId, member.getMemberId());
        var days = service.days(tripId);
        Day day = service.day(days, dayId);
        var stops = service.stops(day);
        model.addAttribute("trip", trip);
        model.addAttribute("days", days);
        model.addAttribute("day", day);
        model.addAttribute("stops", stops);
        model.addAttribute("weather", service.weather(day, stops));
        model.addAttribute("hasOutdoorStops", stops.stream().anyMatch(stop -> !stop.place().indoor()));
        if (previewToken != null) {
            Preview preview = pendingPreview(session, tripId, day.dayId(), previewToken);
            if (preview != null) model.addAttribute("preview", preview);
            else model.addAttribute("tripError", "미리보기가 만료되었어요. 플랜 B를 다시 생성해 주세요.");
        }
        return "trip-detail";
    }

    @PostMapping("/{tripId}/days/{dayId}/plan-b/preview")
    String preview(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                   @PathVariable long dayId, HttpSession session, RedirectAttributes redirect) {
        try {
            Preview preview = service.preview(member.getMemberId(), tripId, dayId);
            session.setAttribute(PENDING_PLAN_B, preview);
            redirect.addAttribute("previewToken", preview.token());
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("tripError", failure.getMessage());
        }
        return redirectToDay(tripId, dayId, redirect);
    }

    @PostMapping("/{tripId}/days/{dayId}/plan-b/apply")
    String apply(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                 @PathVariable long dayId, @RequestParam String previewToken, HttpSession session,
                 RedirectAttributes redirect) {
        Preview preview = pendingPreview(session, tripId, dayId, previewToken);
        try {
            if (preview == null) throw new TripFailure("미리보기가 만료되었어요. 플랜 B를 다시 생성해 주세요.");
            service.apply(member.getMemberId(), preview);
            if (pendingPreview(session, tripId, dayId, previewToken) != null) session.removeAttribute(PENDING_PLAN_B);
            redirect.addFlashAttribute("tripNotice", "선택한 날짜에 플랜 B를 적용했어요.");
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("tripError", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to save Plan B", failure);
            redirect.addFlashAttribute("tripError", "플랜 B를 저장하지 못했어요. 다시 시도해 주세요.");
            redirect.addAttribute("previewToken", previewToken);
        }
        return redirectToDay(tripId, dayId, redirect);
    }

    @PostMapping("/{tripId}/days/{dayId}/plan-b/restore")
    String restore(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                   @PathVariable long dayId, RedirectAttributes redirect) {
        try {
            service.restore(member.getMemberId(), tripId, dayId);
            redirect.addFlashAttribute("tripNotice", "원래 일정으로 돌아왔어요.");
        } catch (DataAccessException failure) {
            log.warn("Unable to restore original itinerary", failure);
            redirect.addFlashAttribute("tripError", "원래 일정으로 돌아가지 못했어요. 다시 시도해 주세요.");
        }
        return redirectToDay(tripId, dayId, redirect);
    }

    private Preview pendingPreview(HttpSession session, long tripId, long dayId, String token) {
        if (session.getAttribute(PENDING_PLAN_B) instanceof Preview preview
                && preview.tripId() == tripId && preview.dayId() == dayId && preview.token().equals(token)) return preview;
        return null;
    }

    private String redirectToDay(long tripId, long dayId, RedirectAttributes redirect) {
        redirect.addAttribute("dayId", dayId);
        return "redirect:/trips/" + tripId;
    }
}

