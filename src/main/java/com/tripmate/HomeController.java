package com.tripmate;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class HomeController {

    private final HomeVisitCounter visitors;


    HomeController(HomeVisitCounter visitors) {
        this.visitors = visitors;
    }

    @GetMapping("/analytics/home-visitors")
    @ResponseBody
    ResponseEntity<HomeVisitCounter.Report> homeVisitorReport() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(visitors.report());
    }

    @GetMapping("/")
    public String home(HttpSession session, HttpServletResponse response, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        visitors.visit(session).ifPresent(count -> model.addAttribute("homeVisitCount", count));
        return "home";
    }
}