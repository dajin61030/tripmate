package com.tripmate.trip;

import com.tripmate.member.MemberPrincipal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/trips/{tripId}/expenses")
class ExpenseController {
    private static final Logger log = LoggerFactory.getLogger(ExpenseController.class);
    private final ExpenseService service;
    private final ReceiptOcrService ocr;

    ExpenseController(ExpenseService service, ReceiptOcrService ocr) {
        this.service = service;
        this.ocr = ocr;
    }

    @GetMapping
    String index(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId, Model model) {
        model.addAttribute("expensePage", service.page(tripId, member.getMemberId()));
        model.addAttribute("tripId", tripId);
        model.addAttribute("categories", ExpenseData.CATEGORIES);
        model.addAttribute("today", LocalDate.now());
        return "expense-manager";
    }

    @PostMapping
    String add(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
               @RequestParam LocalDate spentDate, @RequestParam String category, @RequestParam int amount,
               @RequestParam(required = false) String storeName, @RequestParam(required = false) String memo,
               @RequestParam(required = false) List<Long> participantIds,
               @RequestParam(defaultValue = "equal") String splitMode,
               @RequestParam(required = false) List<Long> shareMemberIds,
               @RequestParam(required = false) List<Integer> shareAmounts, RedirectAttributes redirect) {
        try {
            service.add(tripId, member.getMemberId(), spentDate, category, amount, storeName, memo,
                    participantIds, splitMode, shareMemberIds, shareAmounts);
            redirect.addFlashAttribute("notice", "경비를 저장했어요.");
            redirect.addFlashAttribute("conversionEvent", "expense_created");
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("error", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to save trip expense", failure);
            redirect.addFlashAttribute("error", "경비를 저장하지 못했어요. 다시 시도해 주세요.");
        }
        return "redirect:/trips/" + tripId + "/expenses";
    }

    @PostMapping("/{expenseId}/delete")
    String delete(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                  @PathVariable long expenseId, RedirectAttributes redirect) {
        try {
            service.delete(tripId, member.getMemberId(), expenseId);
            redirect.addFlashAttribute("notice", "경비를 삭제했어요.");
        } catch (DataAccessException failure) {
            log.warn("Unable to delete trip expense", failure);
            redirect.addFlashAttribute("error", "경비를 삭제하지 못했어요. 다시 시도해 주세요.");
        }
        return "redirect:/trips/" + tripId + "/expenses";
    }

    @PostMapping("/settlements/complete")
    String complete(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                    @RequestParam long fromMemberId, @RequestParam long toMemberId,
                    @RequestParam long amount, RedirectAttributes redirect) {
        try {
            service.markPaid(tripId, member.getMemberId(), fromMemberId, toMemberId, amount);
            redirect.addFlashAttribute("notice", "정산 완료로 기록했어요.");
            redirect.addFlashAttribute("conversionEvent", "settlement_completed");
        } catch (TripFailure failure) {
            redirect.addFlashAttribute("error", failure.getMessage());
        } catch (DataAccessException failure) {
            log.warn("Unable to record settlement", failure);
            redirect.addFlashAttribute("error", "정산 상태를 저장하지 못했어요. 다시 시도해 주세요.");
        }
        return "redirect:/trips/" + tripId + "/expenses";
    }

    @PostMapping(value = "/ocr", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    ResponseEntity<?> ocr(@AuthenticationPrincipal MemberPrincipal member, @PathVariable long tripId,
                          @RequestParam("receipt") MultipartFile receipt) {
        try {
            service.page(tripId, member.getMemberId());
            if (receipt == null || receipt.isEmpty() || receipt.getSize() > ReceiptOcrService.MAX_IMAGE_BYTES) {
                return ResponseEntity.badRequest().body(Map.of("message", "8MB 이하 영수증 이미지 파일을 선택해 주세요."));
            }
            String contentType = receipt.getContentType();
            if (contentType == null || !List.of("image/jpeg", "image/png", "image/webp").contains(contentType)) {
                return ResponseEntity.badRequest().body(Map.of("message", "JPG, PNG, WEBP 이미지만 사용할 수 있어요."));
            }
            byte[] bytes = receipt.getBytes();
            if (!ReceiptOcrService.isSupportedImage(bytes)) {
                return ResponseEntity.badRequest().body(Map.of("message", "파일 내용이 JPG, PNG, WEBP 이미지인지 확인해 주세요."));
            }
            return ResponseEntity.ok(ocr.read(bytes));
        } catch (ResponseStatusException failure) {
            return ResponseEntity.status(failure.getStatusCode()).body(Map.of("message", "이 여행에 접근할 수 없어요."));
        } catch (DataAccessException failure) {
            log.warn("Unable to authorize receipt OCR", failure);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", "영수증을 처리하지 못했어요. 다시 시도해 주세요."));
        } catch (java.io.IOException failure) {
            return ResponseEntity.badRequest().body(Map.of("message", "영수증 파일을 읽지 못했어요."));
        } catch (TripFailure failure) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", failure.getMessage()));
        }
    }
}
