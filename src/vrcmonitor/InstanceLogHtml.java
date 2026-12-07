package vrcmonitor;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Renders an instance list as the HTML shown in the instance-log panes. */
final class InstanceLogHtml {
    private InstanceLogHtml() {}

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    static String render(List<InstanceRecord> records, String emptyMessage) {
        String bg       = Theme.hex(Theme.SURFACE);
        String altBg    = Theme.hex(Theme.SURFACE2);
        String fg       = Theme.hex(Theme.TEXT);
        String dim      = Theme.hex(Theme.TEXT_DIM);
        String link     = Theme.hex(Theme.ACCENT);
        String liveDot  = Theme.hex(Theme.DOT_ONLINE);

        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:Consolas,monospace;font-size:13px;background-color:")
          .append(bg).append(";color:").append(fg).append(";margin:10px;'>");

        if (records.isEmpty()) {
            sb.append("<p style='color:").append(dim).append(";'>").append(escape(emptyMessage)).append("</p>");
        } else {
            sb.append("<table cellspacing='0' cellpadding='6' width='100%'>")
              .append("<tr style='background-color:").append(altBg).append(";'>")
              .append("<th align='left' style='color:").append(dim).append(";'>#</th>")
              .append("<th align='left' style='width:16px;'></th>")
              .append("<th align='left'>World ID</th>")
              .append("<th align='left' style='color:").append(dim).append(";'>Instance ID</th>")
              .append("<th align='left' style='color:").append(dim).append(";'>Logged</th>")
              .append("</tr>");

            for (int i = 0; i < records.size(); i++) {
                InstanceRecord r = records.get(i);
                String rowBg = (i % 2 == 0) ? bg : altBg;
                String dot = r.fromWebSocket ? "<span style='color:" + liveDot + ";'>&#9679;</span>" : "";
                sb.append("<tr style='background-color:").append(rowBg).append(";'>")
                  .append("<td style='color:").append(dim).append(";'>").append(i + 1).append("</td>")
                  .append("<td>").append(dot).append("</td>")
                  .append("<td style='font-size:11px;'><a href='").append(escape(r.launchUrl()))
                      .append("' style='color:").append(link).append(";text-decoration:none;'>")
                      .append(escape(r.worldId)).append("</a></td>")
                  .append("<td style='color:").append(dim).append(";font-size:11px;'>").append(escape(r.instanceId)).append("</td>")
                  .append("<td style='color:").append(dim).append(";'>")
                      .append(r.seenAt.format(CLOCK)).append(" &middot; ").append(timeAgo(r.seenAt)).append("</td>")
                  .append("</tr>");
            }
            sb.append("</table>");
        }
        return sb.append("</body></html>").toString();
    }

    static String timeAgo(LocalDateTime then) {
        long secs = Duration.between(then, LocalDateTime.now()).getSeconds();
        if (secs < 5)     return "just now";
        if (secs < 60)    return secs + " seconds ago";
        if (secs < 3600)  return plural(secs / 60, "minute");
        if (secs < 86400) return plural(secs / 3600, "hour");
        return plural(secs / 86400, "day");
    }

    private static String plural(long n, String unit) {
        return n + " " + unit + (n == 1 ? "" : "s") + " ago";
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
}
