package com.tripmate.member;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.ui.Model;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

@Controller
public class MemberController {

    private static final Logger log = LoggerFactory.getLogger(MemberController.class);
    private final MemberService memberService;
    private final Validator validator;
    private final EmailVerificationService verificationService;

    public MemberController(MemberService memberService, Validator validator,
                            EmailVerificationService verificationService) {
        this.memberService = memberService;
        this.validator = validator;
        this.verificationService = verificationService;
    }

    @InitBinder("signupRequest")
    void configureSignupBinding(WebDataBinder binder) {
        binder.setAllowedFields("email", "password", "passwordConfirm", "nickname");
    }

    @GetMapping("/signup")
    public String signup(Model model) {
        model.addAttribute("signupRequest", new SignupRequest());
        addVerificationState(model, null, null);
        return "signup";
    }

    @GetMapping("/signup/complete")
    public String signupComplete(HttpServletRequest request) {
        Map<String, ?> flash = RequestContextUtils.getInputFlashMap(request);
        if (flash == null || !Boolean.TRUE.equals(flash.get("signupComplete"))) {
            return "redirect:/signup";
        }
        return "signup-complete";
    }

    @PostMapping("/members")
    public String register(@Valid @ModelAttribute("signupRequest") SignupRequest request,
                           BindingResult bindingResult, Model model,
                           RedirectAttributes redirectAttributes, HttpServletResponse response,
                           HttpServletRequest servletRequest) {
        HttpSession session = servletRequest.getSession(false);
        addVerificationState(model, request.getEmail(), session);
        if (bindingResult.hasErrors()) {
            return signupWithErrors(request, bindingResult, model);
        }

        try {
            verificationService.completeSignup(request.getEmail(), session, () -> memberService.register(request));
        } catch (EmailVerificationException exception) {
            bindingResult.rejectValue("email", "verification", exception.getMessage());
            addVerificationState(model, request.getEmail(), session);
            return signupWithErrors(request, bindingResult, model);
        } catch (DuplicateEmailException exception) {
            bindingResult.rejectValue("email", "duplicate", "이미 사용 중인 이메일입니다.");
            return signupWithErrors(request, bindingResult, model);
        } catch (DataAccessException | CannotCreateTransactionException exception) {
            log.warn("Member registration is temporarily unavailable.");
            request.clearPasswords();
            model.addAttribute("formError", "지금은 회원가입을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            return "signup";
        }

        request.clearPasswords();
        redirectAttributes.addFlashAttribute("signupComplete", true);
        redirectAttributes.addFlashAttribute("conversionEvent", "sign_up");
        redirectAttributes.addFlashAttribute("successMessage", "회원가입이 완료되었습니다. 로그인해 주세요.");
        return "redirect:/signup/complete";
    }

    @GetMapping("/members/check-email")
    public ResponseEntity<EmailAvailability> checkEmail(@RequestParam(defaultValue = "") String email) {
        String normalizedEmail = MemberService.normalizeEmail(email);
        if (!validator.validateValue(SignupRequest.class, "email", normalizedEmail).isEmpty()) {
            return availability(HttpStatus.BAD_REQUEST, false, "올바른 이메일 주소를 100자 이내로 입력해 주세요.");
        }
        try {
            boolean available = memberService.isEmailAvailable(normalizedEmail);
            return availability(HttpStatus.OK, available,
                    available ? "사용할 수 있는 이메일입니다." : "이미 사용 중인 이메일입니다.");
        } catch (DataAccessException | CannotCreateTransactionException exception) {
            log.warn("Email availability check is temporarily unavailable.");
            return availability(HttpStatus.SERVICE_UNAVAILABLE, false,
                    "이메일을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/account")
    public String account(@AuthenticationPrincipal MemberPrincipal principal, Model model) {
        model.addAttribute("profileNickname", principal.getNickname());
        Member profile = memberService.findById(principal.getMemberId());
        model.addAttribute("kakaopayLink", profile == null ? "" : profile.getKakaopayLink());
        String settlementAccount = profile == null ? null : profile.getSettlementAccount();
        String[] accountParts = settlementAccount == null || settlementAccount.startsWith("https://")
                ? new String[0] : settlementAccount.split("\\|", -1);
        model.addAttribute("settlementBank", accountParts.length == 3 ? accountParts[0] : "");
        model.addAttribute("settlementAccountNumber", accountParts.length == 3 ? accountParts[1] : "");
        model.addAttribute("settlementAccountHolder", accountParts.length == 3 ? accountParts[2] : "");
        if (principal instanceof SocialMemberPrincipal socialUser) {
            model.addAttribute("profileEmail", socialUser.getEmailAddress());
            String provider = socialUser.getProvider();
            String providerName = switch (provider == null ? "" : provider) {
                case "google" -> "Google";
                case "kakao" -> "카카오";
                case "naver" -> "네이버";
                default -> "소셜";
            };
            model.addAttribute("profileProviderName", providerName);
        } else {
            model.addAttribute("profileEmail", principal.getUsername());
        }
        return "account";
    }

    @ModelAttribute
    void exposeLoginConversion(HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        if (session != null && "login".equals(session.getAttribute("tripmateConversionEvent"))) {
            model.addAttribute("conversionEvent", "login");
            session.removeAttribute("tripmateConversionEvent");
        }
    }

    @PostMapping("/account/payment-links")
    public String paymentLinks(@AuthenticationPrincipal MemberPrincipal principal,
                               @RequestParam(required = false) String kakaopayLink,
                               @RequestParam(required = false) String settlementBank,
                               @RequestParam(required = false) String settlementAccountNumber,
                               @RequestParam(required = false) String settlementAccountHolder,
                               RedirectAttributes redirect) {
        try {
            memberService.updatePaymentLinks(principal.getMemberId(), kakaopayLink,
                    settlementBank, settlementAccountNumber, settlementAccountHolder);
            redirect.addFlashAttribute("paymentLinksNotice", "정산 정보를 저장했어요.");
        } catch (IllegalArgumentException invalid) {
            redirect.addFlashAttribute("paymentLinksError", invalid.getMessage());
        } catch (DataAccessException failure) {
            redirect.addFlashAttribute("paymentLinksError", "송금 링크를 저장하지 못했어요. 다시 시도해 주세요.");
        }
        return "redirect:/account";
    }

    private String signupWithErrors(SignupRequest request, BindingResult bindingResult, Model model) {
        request.clearPasswords();
        BindingResult safeBindingResult = new BeanPropertyBindingResult(request, bindingResult.getObjectName());
        bindingResult.getAllErrors().forEach(error -> {
            if (error instanceof FieldError fieldError
                    && (fieldError.getField().equals("password") || fieldError.getField().equals("passwordConfirm"))) {
                safeBindingResult.addError(new FieldError(fieldError.getObjectName(), fieldError.getField(), null,
                        fieldError.isBindingFailure(), fieldError.getCodes(), fieldError.getArguments(),
                        fieldError.getDefaultMessage()));
            } else {
                safeBindingResult.addError(error);
            }
        });
        model.addAttribute(BindingResult.MODEL_KEY_PREFIX + bindingResult.getObjectName(), safeBindingResult);
        Map<String, String> errors = new LinkedHashMap<>();
        safeBindingResult.getFieldErrors().forEach(error -> errors.putIfAbsent(error.getField(),
                error.getDefaultMessage() == null ? "입력 내용을 확인해 주세요." : error.getDefaultMessage()));
        model.addAttribute("validationErrors", errors);
        if (safeBindingResult.hasGlobalErrors()) {
            model.addAttribute("formError", "입력 내용을 확인한 후 다시 시도해 주세요.");
        }
        return "signup";
    }

    private void addVerificationState(Model model, String email, HttpSession session) {
        EmailVerificationService.Status status = verificationService.status(email, session);
        model.addAttribute("emailVerified", status.verified());
        model.addAttribute("verifiedEmail", status.email());
        model.addAttribute("verificationExpiresInSeconds", status.expiresInSeconds());
    }

    private ResponseEntity<EmailAvailability> availability(HttpStatus status, boolean available, String message) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new EmailAvailability(available, message));
    }

    public record EmailAvailability(boolean available, String message) {
    }
}
