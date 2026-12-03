package com.tripmate.member;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EmailVerificationController {
    private final EmailVerificationService verificationService;

    public EmailVerificationController(EmailVerificationService verificationService) {
        this.verificationService = verificationService;
    }

    @PostMapping("/members/email-verification/send")
    public ResponseEntity<EmailVerificationService.Result> send(@RequestParam(defaultValue = "") String email,
                                                                HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(verificationService.send(email, request.getSession(), request.getRemoteAddr()));
    }

    @PostMapping("/members/email-verification/verify")
    public ResponseEntity<EmailVerificationService.Result> verify(@RequestParam(defaultValue = "") String email,
                                                                  @RequestParam(defaultValue = "") String code,
                                                                  HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(verificationService.verify(email, code, request.getSession(false)));
    }

    @ExceptionHandler(EmailVerificationException.class)
    public ResponseEntity<EmailVerificationService.Result> verificationError(EmailVerificationException exception) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(exception.getStatus())
                .cacheControl(CacheControl.noStore());
        if (exception.getRetryAfterSeconds() > 0) {
            response.header(HttpHeaders.RETRY_AFTER, Integer.toString(exception.getRetryAfterSeconds()));
        }
        return response.body(new EmailVerificationService.Result(exception.getMessage(), false,
                exception.getRetryAfterSeconds(), 0));
    }

    @ExceptionHandler({DataAccessException.class, CannotCreateTransactionException.class})
    public ResponseEntity<EmailVerificationService.Result> databaseError() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore())
                .body(new EmailVerificationService.Result("이메일을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.",
                        false, 0, 0));
    }
}
