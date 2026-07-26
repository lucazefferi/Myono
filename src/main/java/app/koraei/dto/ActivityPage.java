package app.koraei.dto;

import java.util.List;

/**
 * One page of activities plus what the view needs to draw the pager and filters (RF-07).
 *
 * @param rows          the activities on this page
 * @param page          zero-based index of the current page
 * @param totalPages    how many pages exist in total
 * @param totalElements matching activities across all pages
 * @param availableSports sports this athlete has actually recorded, for the filter dropdown -
 *                        offering every sport the format knows would mostly list empty options
 */
public record ActivityPage(
        List<ActivitySummary> rows,
        int page,
        int totalPages,
        long totalElements,
        List<String> availableSports) {

    public boolean hasPrevious() {
        return page > 0;
    }

    public boolean hasNext() {
        return page + 1 < totalPages;
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }
}
