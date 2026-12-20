package in.aquarent.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

final class BillingPeriods {
    private BillingPeriods() {}

    static List<Period> due(LocalDate start, LocalDate finalDay, LocalDate through, int day, String monthEndRule,
            boolean prorate, BigDecimal fullRent, List<Pause> pauses) {
        List<Period> periods = new ArrayList<>();
        LocalDate cap = finalDay == null ? through : min(finalDay, through);
        YearMonth anchorMonth = YearMonth.from(start);
        if (start.isBefore(anchor(anchorMonth, day, monthEndRule))) {
            anchorMonth = anchorMonth.minusMonths(1);
        }
        LocalDate startOfCycle = anchor(anchorMonth, day, monthEndRule);
        while (!startOfCycle.isAfter(cap)) {
            anchorMonth = anchorMonth.plusMonths(1);
            LocalDate cycleEnd = anchor(anchorMonth, day, monthEndRule);
            LocalDate actualStart = max(start, startOfCycle);
            LocalDate actualEnd = finalDay == null ? cycleEnd : min(cycleEnd, finalDay.plusDays(1));
            if (actualStart.isAfter(cap) || !actualStart.isBefore(actualEnd)) {
                break;
            }
            long days = ChronoUnit.DAYS.between(actualStart, actualEnd);
            for (Pause pause : pauses) {
                LocalDate from = max(actualStart, pause.starts());
                LocalDate to = pause.ends() == null ? actualEnd : min(actualEnd, pause.ends());
                if (from.isBefore(to)) {
                    days -= ChronoUnit.DAYS.between(from, to);
                }
            }
            if (days > 0) {
                BigDecimal amount = prorate ? fullRent.multiply(BigDecimal.valueOf(days))
                        .divide(BigDecimal.valueOf(ChronoUnit.DAYS.between(startOfCycle, cycleEnd)), 2, RoundingMode.HALF_UP)
                        : fullRent;
                periods.add(new Period(actualStart, actualEnd.minusDays(1), amount));
            }
            startOfCycle = cycleEnd;
        }
        return periods;
    }

    private static LocalDate anchor(YearMonth month, int day, String rule) {
        if (day > month.lengthOfMonth() && rule.equals("NEXT_MONTH")) {
            return month.plusMonths(1).atDay(1);
        }
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    record Pause(LocalDate starts, LocalDate ends) {}
    record Period(LocalDate start, LocalDate end, BigDecimal rent) {}
}
