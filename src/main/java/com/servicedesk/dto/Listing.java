package com.servicedesk.dto;

import java.util.*;
import org.springframework.data.domain.*;

public record Listing<T>(List<T> items, long total, int page, int size) {
    public static <T> Listing<T> of(Page<T> result) {
        return new Listing<>(result.getContent(), result.getTotalElements(), result.getNumber(), result.getSize());
    }

    public record Options(Integer page, Integer size, String sort, String direction) {
        public Pageable pageable(String... allowed) {
            int index = page == null ? 0 : page;
            int limit = size == null ? 20 : size;
            String property = sort == null ? "id" : sort;
            if (index < 0 || index > 100000 || limit < 1 || limit > 100 || !List.of(allowed).contains(property))
                throw new IllegalArgumentException();
            Sort order = Sort.by(Sort.Direction.fromString(direction == null ? "desc" : direction), property);
            return PageRequest.of(index, limit, property.equals("id") ? order : order.and(Sort.by("id")));
        }
    }
}
