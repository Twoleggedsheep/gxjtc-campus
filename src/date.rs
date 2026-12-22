//! 极简日期库（Howard Hinnant 的 days_from_civil / civil_from_days 算法），
//! 无外部依赖，对应原版 java.time.LocalDate / Calendar 的最小能力集。

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct Date {
    pub y: i32,
    pub m: u32,
    pub d: u32,
}

fn is_leap(y: i32) -> bool {
    (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
}

fn days_in_month(y: i32, m: u32) -> u32 {
    match m {
        1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
        4 | 6 | 9 | 11 => 30,
        2 => {
            if is_leap(y) {
                29
            } else {
                28
            }
        }
        _ => 30,
    }
}

impl Date {
    pub fn from_ymd(y: i32, m: u32, d: u32) -> Option<Date> {
        if m == 0 || m > 12 || d == 0 || d > days_in_month(y, m) {
            return None;
        }
        Some(Date { y, m, d })
    }

    pub fn parse(s: &str) -> Option<Date> {
        let parts: Vec<&str> = s.split(['-', '/']).collect();
        if parts.len() != 3 {
            return None;
        }
        Date::from_ymd(
            parts[0].parse().ok()?,
            parts[1].parse().ok()?,
            parts[2].parse().ok()?,
        )
    }

    /// 自 1970-01-01 起的天数（可为负）。
    pub fn days_from_epoch(&self) -> i64 {
        let y = self.y as i64 - if self.m <= 2 { 1 } else { 0 };
        let era = if y >= 0 { y } else { y - 399 } / 400;
        let yoe = y - era * 400;
        let m = self.m as i64;
        let d = self.d as i64;
        let doy = (153 * (m + if m > 2 { -3 } else { 9 }) + 2) / 5 + d - 1;
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        era * 146097 + doe - 719468
    }

    pub fn from_days_from_epoch(z: i64) -> Date {
        let z = z + 719468;
        let era = if z >= 0 { z } else { z - 146096 } / 146097;
        let doe = z - era * 146097;
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        let y = yoe + era * 400;
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        let mp = (5 * doy + 2) / 153;
        let d = doy - (153 * mp + 2) / 5 + 1;
        let m = mp + if mp < 10 { 3 } else { -9 };
        let y = y + if m <= 2 { 1 } else { 0 };
        Date { y: y as i32, m: m as u32, d: d as u32 }
    }

    /// 星期几：周一=1 … 周日=7（对齐 java.time.DayOfWeek.getValue()）。
    pub fn weekday(&self) -> i32 {
        // 1970-01-01 是周四(4)。days % 7 0 => 周四。
        let w = (self.days_from_epoch() + 3).rem_euclid(7) + 1;
        w as i32
    }

    pub fn add_days(&self, n: i64) -> Date {
        Date::from_days_from_epoch(self.days_from_epoch() + n)
    }

    pub fn days_between(a: Date, b: Date) -> i64 {
        b.days_from_epoch() - a.days_from_epoch()
    }

    pub fn format(&self) -> String {
        format!("{:04}-{:02}-{:02}", self.y, self.m, self.d)
    }
}

/// 本地当前日期（系统时钟，UTC 偏移由系统提供）。
pub fn today() -> Date {
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default();
    let secs = now.as_secs() as i64;
    Date::from_days_from_epoch(secs.div_euclid(86400))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn weekday_matches_calendar() {
        // 2026-12-18 是周五
        assert_eq!(Date::from_ymd(2026, 12, 18).unwrap().weekday(), 5);
        // 2026-09-02 是周三
        assert_eq!(Date::from_ymd(2026, 9, 2).unwrap().weekday(), 3);
        // 1970-01-01 周四
        assert_eq!(Date::from_ymd(1970, 1, 1).unwrap().weekday(), 4);
    }

    #[test]
    fn add_days_roundtrip() {
        let d = Date::from_ymd(2026, 12, 18).unwrap();
        assert_eq!(d.add_days(1), Date::from_ymd(2026, 12, 19).unwrap());
        assert_eq!(d.add_days(-18), Date::from_ymd(2026, 11, 30).unwrap());
        assert_eq!(d.add_days(14).format(), "2027-01-01");
    }
}
