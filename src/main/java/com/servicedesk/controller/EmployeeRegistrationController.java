package com.servicedesk.controller;

import com.servicedesk.dto.Listing;
import com.servicedesk.dto.registration.*;
import com.servicedesk.enums.RegistrationStatus;
import com.servicedesk.service.EmployeeRegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/employee-registrations")
public class EmployeeRegistrationController {
    private final EmployeeRegistrationService registrations;

    public EmployeeRegistrationController(EmployeeRegistrationService registrations) {
        this.registrations = registrations;
    }

    @PostMapping
    public ResponseEntity<RegistrationCodeResponse> authorise(@Valid @RequestBody AuthoriseEmployeeRequest input) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(registrations.authorise(input));
    }

    @GetMapping
    public Listing<RegistrationSummary> list(Listing.Options options,
            @RequestParam(required = false) RegistrationStatus status) {
        return registrations.list(options, status);
    }

    @PostMapping("/{id}/regenerate")
    public ResponseEntity<RegistrationCodeResponse> regenerate(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(registrations.regenerate(id));
    }

    @PatchMapping("/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable long id) {
        registrations.revoke(id);
    }
}
