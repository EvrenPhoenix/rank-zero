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

/** Minutes east of UTC in the zone right now (120 for Berlin in summer, -300 for New York in winter). */
export function utcOffsetMinutes(tz: string, nowMs = Date.now()): number {
  const f = new Intl.DateTimeFormat("en-CA", {
    timeZone: tz,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  });
  const p = Object.fromEntries(f.formatToParts(new Date(nowMs)).map((x) => [x.type, Number(x.value)]));
  const wall = Date.UTC(p.year!, p.month! - 1, p.day!, p.hour!, p.minute!);
  return Math.round((wall - Math.floor(nowMs / 60_000) * 60_000) / 60_000);
}
