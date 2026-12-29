package com.businessos.paypage;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The customer's page. Open to anyone, read only. */
@RestController
@Profile("!test")
public class PublicPayController {

    private final PayPageService service;

    public PublicPayController(PayPageService service) {
        this.service = service;
    }

    @GetMapping("/api/public/pay/{token}")
    public PublicPayPage page(@PathVariable String token) {
        return service.publicPage(token);
    }
}
