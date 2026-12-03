package com.tripmate.trip;

import com.tripmate.member.MemberPrincipal;
import com.tripmate.trip.TripData.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Value;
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
    @Value("${NAVER_MAP_CLIENT_ID:}")
    private String naverMapClientId = "";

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
                  BindingResult errors, Model model, RedirectAttributes redirect) {
        if (errors.hasErrors()) return "trip-form";
        try {
            CreatedTrip created = service.create(member.getMemberId(), form);
            String notice = created.searchOnly() ? "AI 추천이 잠시 어려워 네이버에서 확인된 장소로 일정을 구성했어요." : "";
            if (!created.shortDays().isEmpty()) {
                String days = created.shortDays().stream().map(day -> day + "일차").collect(Collectors.joining(", "));
                notice = (notice + " " + days + "에는 검색으로 확인된 장소가 적어 일부 일정이 비어 있어요.").strip();
            }
            if (!notice.isEmpty()) redirect.addFlashAttribute("tripNotice", notice);
            redirect.addFlashAttribute("conversionEvent", "trip_created");
            return "redirect:/trips/" + created.id();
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
                  @RequestParam(defaultValue = "0") String planBRetry,
                  HttpSession session, Model model) {
        Trip trip = service.trip(tripId, member.getMemberId());
        var days = service.days(tripId);
        Day day = service.day(days, dayId);
        var stops = service.stops(day);
        model.addAttribute("trip", trip);
        model.addAttribute("days", days);
        model.addAttribute("day", day);
        model.addAttribute("dayRegion", service.dayRegion(trip, day));
        model.addAttribute("stops", stops);
        model.addAttribute("charts", service.charts(tripId));
        model.addAttribute("weather", service.weather(day, stops));
        model.addAttribute("hasOutdoorStops", stops.stream().anyMatch(stop -> stop.place().located() && !stop.place().indoor()));
        var locatedStops = stops.stream().filter(stop -> stop.place().located()).toList();
        BigDecimal mapLat = locatedStops.isEmpty() ? new BigDecimal("37.5665")
                : locatedStops.stream().map(stop -> stop.place().lat()).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(locatedStops.size()), 6, java.math.RoundingMode.HALF_UP);
        BigDecimal mapLng = locatedStops.isEmpty() ? new BigDecimal("126.9780")
                : locatedStops.stream().map(stop -> stop.place().lng()).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(locatedStops.size()), 6, java.math.RoundingMode.HALF_UP);
        model.addAttribute("naverMapClientId", naverMapClientId);
        model.addAttribute("mapLat", mapLat);
        model.addAttribute("mapLng", mapLng);
        if (previewToken != null) {
            Preview preview = pendingPreview(session, tripId, day.dayId(), previewToken);
            if (preview != null) model.addAttribute("preview", preview);
            else model.addAttribute("tripError", "미리보기가 만료되었어요. 플랜 B를 다시 생성해 주세요.");
        } else if ("1".equals(planBRetry)) {
            model.addAttribute("tripError", "이전 화면에서 보낸 요청이 만료되었어요. 플랜 B 미리보기를 다시 눌러 주세요.");
        }
        return "trip-detail";
    }

    @GetMapping("/{tripId}/days/{dayId}/place-reviews")
    @ResponseBody
    ResponseEntity<?> placeReviews(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                                   @PathVariable long dayId, @RequestParam String name, @RequestParam String address) {
        try {
            return ResponseEntity.ok(service.blogPosts(member.getMemberId(), tripId, dayId, name, address));
        } catch (TripFailure failure) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", failure.getMessage()));
        } catch (DataAccessException failure) {
            log.warn("Unable to load place reviews", failure);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "블로그 글을 불러오지 못했어요. 잠시 후 다시 시도해 주세요."));
        }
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

    @PostMapping("/{tripId}/days/{dayId}/stops")
    String addStop(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                   @PathVariable long dayId, @Valid @ModelAttribute ManualStopForm form,
                   BindingResult errors, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            redirect.addFlashAttribute("openStopForm", true);
            redirect.addFlashAttribute("stopError", "장소명은 100자 이내로 입력하고 시작·종료 시간을 확인해 주세요.");
            return redirectToDay(tripId, dayId, redirect);
        }
        try {
            service.addManualStop(member.getMemberId(), tripId, dayId, form);
            redirect.addFlashAttribute("tripNotice", "일정을 추가했어요.");
            return redirectToDay(tripId, dayId, redirect);
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("stopError", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to add manual itinerary stop", failure);
            redirect.addFlashAttribute("stopError", "일정을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        redirect.addFlashAttribute("openStopForm", true);
        return redirectToDay(tripId, dayId, redirect);
    }

    @PostMapping("/{tripId}/days/{dayId}/reorder")
    String reorder(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                   @PathVariable long dayId, @RequestParam List<Integer> sortOrders,
                   RedirectAttributes redirect) {
        try {
            service.reorder(member.getMemberId(), tripId, dayId, sortOrders);
            redirect.addFlashAttribute("tripNotice", "일정 순서를 저장했어요.");
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("tripError", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to reorder itinerary", failure);
            redirect.addFlashAttribute("tripError", "일정 순서를 저장하지 못했어요. 다시 시도해 주세요.");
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

