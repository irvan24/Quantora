package com.quantora.backend.mail;

/**
 * Shared HTML and plain-text layout for Sapio transactional messages.
 * Table-based markup and inline CSS keep the messages readable in common clients.
 */
public final class TransactionalEmailLayout {

    private TransactionalEmailLayout() {
    }

    public static String html(String preview, String heading, String bodyHtml, String footerHtml) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background:#f7f6f2;color:#202321;">
                  <div style="display:none;max-height:0;overflow:hidden;">%s</div>
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#f7f6f2;">
                    <tr>
                      <td align="center" style="padding:32px 16px;">
                        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:520px;background:#ffffff;border:1px solid #dddfd7;border-radius:16px;">
                          <tr>
                            <td style="padding:28px 28px 8px;font-family:Georgia,'Times New Roman',serif;font-size:28px;letter-spacing:-0.06em;color:#202321;">
                              sapio
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:8px 28px 0;font-family:Arial,Helvetica,sans-serif;font-size:22px;line-height:1.3;color:#202321;">
                              %s
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:16px 28px 8px;font-family:Arial,Helvetica,sans-serif;font-size:15px;line-height:1.6;color:#3d413c;">
                              %s
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:8px 28px 28px;font-family:Arial,Helvetica,sans-serif;font-size:13px;line-height:1.6;color:#62665f;">
                              %s
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(escape(heading), escape(preview), escape(heading), bodyHtml, footerHtml);
    }

    public static String button(String href, String label) {
        String safeHref = escape(href);
        return """
                <p style="margin:24px 0;">
                  <a href="%s" style="display:inline-block;padding:12px 20px;background:#202321;color:#f7f6f2;text-decoration:none;border-radius:999px;font-family:Arial,Helvetica,sans-serif;font-size:14px;">
                    %s
                  </a>
                </p>
                <p style="margin:0 0 8px;font-size:13px;line-height:1.6;color:#62665f;">
                  If the button does not work, copy this link into your browser:<br>
                  <a href="%s" style="color:#202321;word-break:break-all;">%s</a>
                </p>
                """.formatted(safeHref, escape(label), safeHref, safeHref);
    }

    public static String text(String heading, String body, String footer) {
        return heading + "\n\n" + body + "\n\n" + footer + "\n";
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
