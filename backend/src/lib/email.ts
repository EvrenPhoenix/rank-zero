/**
 * Email sending behind an interface so a real provider (Resend, Cloudflare
 * Email) can be plugged in later by config only (EMAIL_PROVIDER), no code
 * changes at call sites. Phase 1: no domain yet, so only "log".
 */
export interface EmailMessage {
  to: string;
  subject: string;
  text: string;
}

export interface EmailSender {
  readonly name: string;
  send(message: EmailMessage): Promise<void>;
}

/** Dev/staging: writes the message to the Worker log instead of emailing it. */
export class LogEmailSender implements EmailSender {
  readonly name = "log";
  async send(m: EmailMessage) {
    console.info(`[email:log] to=${m.to} subject="${m.subject}"\n${m.text}`);
  }
}

export function emailSenderFor(env: Pick<Env, "EMAIL_PROVIDER">): EmailSender {
  switch (env.EMAIL_PROVIDER) {
    case "log":
    case undefined:
    case "":
      return new LogEmailSender();
    default:
      // Add e.g. `case "resend": return new ResendEmailSender(env.RESEND_API_KEY)` when a domain exists.
      throw new Error(`Unknown EMAIL_PROVIDER "${env.EMAIL_PROVIDER}"`);
  }
}
