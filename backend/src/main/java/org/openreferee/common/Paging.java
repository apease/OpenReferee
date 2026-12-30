package org.openreferee.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** Builds bounded page requests from client-supplied page numbers and sizes. */
public final class Paging {

    public static final int MAX_SIZE = 200;

    private Paging() {}

    public static PageRequest of(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_SIZE), sort);
    }
}
