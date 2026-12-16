package com.servicedesk.controller;

import com.servicedesk.service.Management;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api")
public class ManagementController {
    private final Management management;

    public ManagementController(Management management) { this.management=management; }

    @GetMapping("/work/catalogue")
    public List<Map<String,Object>> catalogue(@RequestParam Management.Kind kind) {
        return management.catalogue(kind);
    }

    @PutMapping("/admin/catalogue")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void catalogue(@Valid @RequestBody Management.Catalogue input) { management.catalogue(input); }

    @GetMapping("/admin/departments")
    public List<Map<String,Object>> departments() {
        return management.departments();
    }

    @PostMapping("/admin/departments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void department(@Valid @RequestBody Management.Department input) {
        management.department(input);
    }

    @GetMapping("/admin/people")
    public List<Map<String,Object>> people(@RequestParam(required=false) Long departmentId, @RequestParam(defaultValue="0") int page) {
        return management.people(departmentId,page);
    }

    @PatchMapping("/admin/people/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void account(@PathVariable long id, @Valid @RequestBody Management.Account input) {
        management.account(id,input);
    }

    @PutMapping("/admin/engineers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void profile(@PathVariable long id, @Valid @RequestBody Management.Profile input) {
        management.profile(id,input);
    }

    @PatchMapping("/work/availability")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void availability(@RequestParam boolean available) {
        management.availability(available);
    }

    @GetMapping("/admin/policies")
    public List<Map<String,Object>> policies() {
        return management.policies();
    }

    @PutMapping("/admin/policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void policy(@Valid @RequestBody Management.Policy input) {
        management.policy(input);
    }

    @GetMapping("/admin/escalations")
    public List<Map<String,Object>> escalations(@RequestParam(defaultValue="0") int page) {
        return management.escalations(page);
    }

    @PostMapping("/admin/assets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void asset(@Valid @RequestBody Management.Asset input) {
        management.asset(input);
    }

    @GetMapping("/work/assets")
    public List<Map<String,Object>> assets(@RequestParam(defaultValue="") String q, @RequestParam(defaultValue="") String status, @RequestParam(defaultValue="0") int page) {
        return management.assets(q,status,page);
    }

    @PatchMapping("/admin/assets/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(@PathVariable long id, @Valid @RequestBody Management.Movement input) {
        management.move(id,input);
    }

    @GetMapping("/admin/assets/{id}/history")
    public List<Map<String,Object>> assetHistory(@PathVariable long id) {
        return management.assetHistory(id);
    }

    @GetMapping("/admin/assets/{id}/incidents")
    public List<Map<String,Object>> incidents(@PathVariable long id) {
        return management.incidents(id);
    }

    @GetMapping("/admin/audit")
    public List<Map<String,Object>> auditLog(@RequestParam(defaultValue="") String action, @RequestParam(defaultValue="0") int page) {
        return management.auditLog(action,page);
    }

    @GetMapping("/work/notifications")
    public List<Map<String,Object>> notifications(@RequestParam(defaultValue="0") int page) {
        return management.notifications(page);
    }

    @GetMapping("/work/notifications/unread")
    public long unread() {
        return management.unread();
    }

    @PatchMapping("/work/notifications")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@RequestParam(required=false) Long notificationId) {
        management.read(notificationId);
    }
}
