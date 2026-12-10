/** Local date/hour for a player's IANA timezone (Workers support Intl time zones). */
export function isValidTimeZone(tz: string): boolean {
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: tz });
    return true;
  } catch {
    return false;
  }
}

function parts(tz: string, nowMs: number) {
  const f = new Intl.DateTimeFormat("en-CA", {
    timeZone: tz,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    hourCycle: "h23",
  });
  return Object.fromEntries(f.formatToParts(new Date(nowMs)).map((p) => [p.type, p.value]));
}

export function localDate(tz: string, nowMs = Date.now()): string {
  const p = parts(tz, nowMs);
  return `${p.year}-${p.month}-${p.day}`;
}

export function localHour(tz: string, nowMs = Date.now()): number {
  return Number(parts(tz, nowMs).hour);
}
