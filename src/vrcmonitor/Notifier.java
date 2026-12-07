package vrcmonitor;

import java.util.concurrent.TimeUnit;

/** Desktop notifications using whatever the OS provides. */
final class Notifier {
    private Notifier() {}

    /** Shows a notification; throws if the OS mechanism is unavailable so the caller can fall back. */
    static void send(String title, String message) throws Exception {
        String os = System.getProperty("os.name").toLowerCase();
        if      (os.contains("win")) windowsToast(title, message);
        else if (os.contains("mac")) run("osascript", "-e",
            "display notification \"" + escapeQuotes(message) + "\" with title \"" + escapeQuotes(title) + "\"");
        else                         run("notify-send", "--app-name=VRChat Monitor", "--icon=dialog-information", title, message);
    }

    private static void windowsToast(String title, String message) throws Exception {
        String t = title.replace("'", "''");
        String m = message.replace("'", "''");
        String script = String.join(" ; ",
            "[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType=WindowsRuntime] | Out-Null",
            "$template = [Windows.UI.Notifications.ToastNotificationManager]::GetTemplateContent([Windows.UI.Notifications.ToastTemplateType]::ToastText02)",
            "$xml = [xml]$template.GetXml()",
            "$nodes = $xml.GetElementsByTagName('text')",
            "$nodes[0].AppendChild($xml.CreateTextNode('" + t + "')) | Out-Null",
            "$nodes[1].AppendChild($xml.CreateTextNode('" + m + "')) | Out-Null",
            "$doc = New-Object Windows.Data.Xml.Dom.XmlDocument",
            "$doc.LoadXml($xml.OuterXml)",
            "$toast = [Windows.UI.Notifications.ToastNotification]::new($doc)",
            "[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier('VRChat Monitor').Show($toast)");
        run("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script);
    }

    private static String escapeQuotes(String s) { return s.replace("\"", "\\\""); }

    private static void run(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly();
    }
}
