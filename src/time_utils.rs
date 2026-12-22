//! 周次与日期算法，逐行对照 `utils.o000oOoO`（WakeUp 6.4.0）实现。
//!
//! 核心公式（以周一为周首）：
//! ```text
//! diff    = date.weekday - start.weekday   // 周一=1..周日=7
//! between = date - start 的天数
//! shang   = if diff >= 0 { (between - diff) / 7 } else { (between - (diff + 7)) / 7 }
//! week    = shang + 1
//! ```
//! 与 Java 的 `/` 一样，向零截断的整数除法（Rust 默认即向零截断）。

use crate::date::Date;
use crate::model::TimeDetail;

/// 计算给定具体日期的周次（以周一为周首）。
pub fn week_of_local(start: Date, date: Date) -> i32 {
    let w2 = start.weekday();
    let w = date.weekday();
    let between = Date::days_between(start, date) as i32;
    let diff = w - w2;
    let shang = if diff >= 0 {
        (between - diff) / 7
    } else {
        (between - (diff + 7)) / 7
    };
    shang + 1
}

/// 等价 `o000oOoO.OooO0o(str, z, i1,i2,i3)`：以 today 为基准（可选 +1 天，对应原版 z 参数）的周次。
pub fn week_of_today(start_date: &str, today: Date, z: bool) -> i32 {
    match Date::parse(start_date) {
        Some(start) => week_of_local(start, if z { today.add_days(1) } else { today }),
        None => 0,
    }
}

/// 等价 `o000oOoO.OooO0oo(str, date)`。
pub fn week_of(start_date: &str, date: Date) -> i32 {
    match Date::parse(start_date) {
        Some(start) => week_of_local(start, date),
        None => 0,
    }
}

/// 等价 `o000oOoO.OooO0o0`：date 与 today 相差天数。
pub fn days_since(today: Date, target: Date) -> i64 {
    Date::days_between(today, target)
}

/// 等价 `o000oOoO.OooOO0o(startDate, week, day)`：某周星期几(1..7)对应的日期字符串。
pub fn date_of_week_day(start_date: &str, week: i32, day: i32) -> String {
    let start = Date::parse(start_date).unwrap_or(Date::from_ymd(2026, 9, 2).unwrap());
    let w2 = start.weekday();
    let target = start.add_days(((week - 1) * 7 + (day - w2)) as i64);
    target.format()
}

/// 等价 `o000oOoO.OooOOOo(startDate, week)`：返回该周 7 天的 (weekday, month, day)，周一开头。
pub fn week_days(start_date: &str, week: i32) -> Vec<(i32, u32, u32)> {
    let start = Date::parse(start_date).unwrap_or(Date::from_ymd(2026, 9, 2).unwrap());
    let w2 = start.weekday();
    let base = start.add_days(((week - 1) * 7 - w2 + 1) as i64);
    (0..7)
        .map(|i| {
            let d = base.add_days(i as i64);
            (d.weekday(), d.m, d.d)
        })
        .collect()
}

/// 解析 "HH:mm" 为分钟数。
pub fn parse_hhmm(s: &str) -> Option<u32> {
    let mut it = s.trim().split(':');
    let h: u32 = it.next()?.parse().ok()?;
    let m: u32 = it.next()?.parse().ok()?;
    if h >= 24 || m >= 60 {
        return None;
    }
    Some(h * 60 + m)
}

/// 等价 `o000oOoO.OooO0O0(str, addMinutes)`："HH:mm" 加分钟（超过 23:59 归零）。
pub fn add_minutes_hhmm(s: &str, add: i32) -> String {
    let Some(total) = parse_hhmm(s) else { return s.to_string() };
    let total = (total as i64 + add as i64).rem_euclid(24 * 60) as u32;
    format!("{:02}:{:02}", total / 60, total % 60)
}

/// 等价 `o000oOoO.OooOOO0` 的结束时间部分：返回 (结束日期, 结束时间)。
pub fn course_end_datetime(
    start_date: &str,
    week: i32,
    day: i32,
    own_time: bool,
    own_end_time: &str,
    start_node: i32,
    step: i32,
    time_table: &[TimeDetail],
) -> Option<(Date, String)> {
    let d = date_of_week_day(start_date, week, day);
    let date = Date::parse(&d)?;
    let end_time = if own_time {
        own_end_time.to_string()
    } else {
        let idx = (start_node + step - 2) as usize;
        time_table
            .get(idx)
            .map(|t| t.end_time.clone())
            .unwrap_or_default()
    };
    Some((date, end_time))
}

/// 检查时间字符串合法性。
pub fn is_valid_hhmm(s: &str) -> bool {
    parse_hhmm(s).is_some()
}

/// 字符串 "HH:mm" 是否合法区间（开始 < 结束）。
pub fn valid_time_range(start: &str, end: &str) -> bool {
    matches!((parse_hhmm(start), parse_hhmm(end)), (Some(a), Some(b)) if a < b)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn d(y: i32, m: u32, dd: u32) -> Date {
        Date::from_ymd(y, m, dd).unwrap()
    }

    #[test]
    fn week_formula() {
        // 2026-09-02 周三开学：9-2(周三)=第1周
        let start = d(2026, 9, 2);
        assert_eq!(week_of_local(start, d(2026, 9, 2)), 1);
        // 9-7 周一仍属第1周（开学周三所在周为第1周）
        assert_eq!(week_of_local(start, d(2026, 9, 7)), 1);
        // 9-14 周一 = 第2周
        assert_eq!(week_of_local(start, d(2026, 9, 14)), 2);
        // 9-1 周二在开学前 => 第0周（Java 同公式）
        assert_eq!(week_of_local(start, d(2026, 9, 1)), 0);
        // 9-16 周三 = 第3周
        assert_eq!(week_of_local(start, d(2026, 9, 16)), 3);
        // 2026-12-18 周五
        let wk = week_of_local(start, d(2026, 12, 18));
        // 9-2 起第 16 周周三 12-16，周五同周 => 16
        assert_eq!(wk, 16);
    }

    #[test]
    fn date_of_week_day_roundtrip() {
        assert_eq!(date_of_week_day("2026-9-2", 1, 3), "2026-09-02");
        assert_eq!(date_of_week_day("2026-9-2", 1, 1), "2026-08-31");
        assert_eq!(date_of_week_day("2026-9-2", 2, 1), "2026-09-07");
        assert_eq!(date_of_week_day("2026-9-2", 16, 5), "2026-12-18");
    }

    #[test]
    fn add_minutes() {
        assert_eq!(add_minutes_hhmm("08:00", 45), "08:45");
        assert_eq!(add_minutes_hhmm("23:30", 60), "00:30");
    }

    #[test]
    fn week_days_monday_first() {
        let w = week_days("2026-9-2", 1);
        assert_eq!(w, vec![(1, 8, 31), (2, 9, 1), (3, 9, 2), (4, 9, 3), (5, 9, 4), (6, 9, 5), (7, 9, 6)]);
    }
}
