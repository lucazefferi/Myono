package app.myono.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.Notice;
import app.myono.dto.NoticeCounts;
import app.myono.repository.NoticeRepository;

/**
 * «Notifiche» (14/12): the flames and the new followers of the last {@link NoticeRepository#DAYS} days, ten a page. Opening
 * the page sees them, so the dot on the top bar's flame goes out.
 */
@Service
public class NoticeService {

    /** One page of notices, and whether there is another after it. */
    public record NoticesPage(List<Notice> notices, int page, boolean more) {

        public NoticesPage {
            notices = notices == null ? null : Collections.unmodifiableList(new ArrayList<>(notices));
        }

        /** The new ones, on top under «Nuove». */
        public List<Notice> fresh() {
            return notices.stream().filter(Notice::fresh).toList();
        }

        /** The ones already seen, under «Prima». */
        public List<Notice> seen() {
            return notices.stream().filter(notice -> !notice.fresh()).toList();
        }
    }

    private final NoticeRepository notices;

    public NoticeService(NoticeRepository notices) {
        this.notices = notices;
    }

    /** The page, read before the notices are marked seen, so the new ones are still told apart on it. */
    public NoticesPage page(UUID viewer, int page) {
        Instant seenBefore = notices.see(viewer).orElse(null);
        List<Notice> rows = notices.page(viewer, page * HistoryAndRecordsService.A_PAGE, HistoryAndRecordsService.A_PAGE + 1);
        boolean more = rows.size() > HistoryAndRecordsService.A_PAGE;
        if (more) {
            rows = rows.subList(0, HistoryAndRecordsService.A_PAGE);
        }
        return new NoticesPage(rows.stream().map(row -> row.seenAgainst(seenBefore)).toList(), page, more);
    }

    /** The new flames and followers, for the top bar. */
    public NoticeCounts counts(UUID viewer) {
        return notices.counts(viewer);
    }
}
