//! 周次列表合并 / 拆分算法，精确移植 `schedule_import.OooOO0O`。

use crate::model::{CourseDetail, CourseEdit};

/// 连续周次合并结果段。
#[derive(Debug, Clone, PartialEq)]
pub struct WeekSegment {
    pub start_week: i32,
    pub end_week: i32,
    /// 0=全周 1=单周 2=双周
    pub r#type: i32,
}

/// 等价 `OooOO0O.OooO(List<Integer>)`：把周次列表合并为 (start, end, type) 段。
///
/// 规则：
/// - 排序去重后，相邻差 1 合并为连续段（type=0）；
/// - 连续差 2 的交替周（如 1,3,5 / 2,4,6）合并为单/双周（首周为奇数则 type=1，偶数则 type=2）；
/// - 其余输出单周段 (w, w, 0)。
pub fn merge_weeks(mut weeks: Vec<i32>) -> Vec<WeekSegment> {
    weeks.sort_unstable();
    weeks.dedup();
    let mut out: Vec<WeekSegment> = Vec::new();
    let mut i = 0usize;
    while i < weeks.len() {
        // 尝试连续段（差 1）
        let start = weeks[i];
        let mut end = start;
        let mut j = i + 1;
        while j < weeks.len() && weeks[j] == end + 1 {
            end = weeks[j];
            j += 1;
        }
        if j - i >= 2 {
            out.push(WeekSegment { start_week: start, end_week: end, r#type: 0 });
            i = j;
            continue;
        }
        // 尝试交替段（差 2）：start, start+2, start+4...
        let mut alt_end = start;
        let mut k = i + 1;
        while k < weeks.len() && weeks[k] == alt_end + 2 {
            alt_end = weeks[k];
            k += 1;
        }
        if k - i >= 2 {
            let ty = if start % 2 == 0 { 2 } else { 1 };
            out.push(WeekSegment { start_week: start, end_week: alt_end, r#type: ty });
            i = k;
            continue;
        }
        out.push(WeekSegment { start_week: start, end_week: start, r#type: 0 });
        i += 1;
    }
    out
}

/// 等价 `OooOO0O.OooO(CourseEditBean) -> List<CourseDetailBean>`：
/// 由编辑视图展开为多条课程明细（按周次段拆分）。
pub fn expand_edit_to_details(edit: &CourseEdit) -> Vec<CourseDetail> {
    let segments = if edit.week_list.is_empty() {
        vec![WeekSegment { start_week: edit.start_week, end_week: edit.end_week, r#type: edit.r#type }]
    } else {
        merge_weeks(edit.week_list.clone())
    };
    let step = (edit.end_node - edit.start_node + 1).max(1);
    segments
        .into_iter()
        .map(|s| CourseDetail {
            id: edit.id,
            day: edit.day,
            room: edit.room.clone(),
            teacher: edit.teacher.clone(),
            start_node: edit.start_node,
            step,
            start_week: s.start_week,
            end_week: s.end_week,
            r#type: s.r#type,
            table_id: edit.table_id,
            level: edit.level,
            own_time: edit.own_time,
            start_time: edit.start_time.clone(),
            end_time: edit.end_time.clone(),
            course_note: edit.course_note.clone(),
            week_notes: edit.week_notes.clone(),
            source: edit.source,
            label: edit.label,
        })
        .collect()
}

/// 等价 `OooOO0O.OooOO0(CourseDetailBean) -> CourseEditBean`：单条明细转编辑视图（带周次列表）。
/// type=1/2 时若起始周奇偶不匹配则起始周 +1，再按步长 2 生成周列表。
pub fn detail_to_edit(detail: &CourseDetail, base: Option<&crate::model::CourseBase>) -> CourseEdit {
    let mut week_list = Vec::new();
    match detail.r#type {
        1 | 2 => {
            let mut w = detail.start_week;
            if (detail.r#type == 1 && w % 2 == 0) || (detail.r#type == 2 && w % 2 == 1) {
                w += 1;
            }
            let mut cur = w;
            while cur <= detail.end_week {
                week_list.push(cur);
                cur += 2;
            }
        }
        _ => {
            for w in detail.start_week..=detail.end_week {
                week_list.push(w);
            }
        }
    }
    CourseEdit {
        id: detail.id,
        day: detail.day,
        room: detail.room.clone(),
        teacher: detail.teacher.clone(),
        start_node: detail.start_node,
        end_node: detail.start_node + detail.step - 1,
        start_week: detail.start_week,
        end_week: detail.end_week,
        week_list,
        r#type: detail.r#type,
        table_id: detail.table_id,
        level: detail.level,
        own_time: detail.own_time,
        start_time: detail.start_time.clone(),
        end_time: detail.end_time.clone(),
        course_note: detail.course_note.clone(),
        course_name: base.map(|b| b.course_name.clone()).unwrap_or_default(),
        color: base.map(|b| b.color.clone()).unwrap_or_default(),
        note: base.map(|b| b.note.clone()).unwrap_or_default(),
        credit: base.map(|b| b.credit).unwrap_or(0.0),
        week_notes: detail.week_notes.clone(),
        source: detail.source,
        label: detail.label,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn consecutive_merge() {
        let r = merge_weeks(vec![1, 2, 3, 4]);
        assert_eq!(r, vec![WeekSegment { start_week: 1, end_week: 4, r#type: 0 }]);
    }

    #[test]
    fn odd_even_merge() {
        let odd = merge_weeks(vec![1, 3, 5]);
        assert_eq!(odd, vec![WeekSegment { start_week: 1, end_week: 5, r#type: 1 }]);
        let even = merge_weeks(vec![2, 4, 6]);
        assert_eq!(even, vec![WeekSegment { start_week: 2, end_week: 6, r#type: 2 }]);
    }

    #[test]
    fn mixed_merge() {
        let r = merge_weeks(vec![1, 2, 4, 6, 9]);
        assert_eq!(r.len(), 3);
        assert_eq!(r[0], WeekSegment { start_week: 1, end_week: 2, r#type: 0 });
        assert_eq!(r[1], WeekSegment { start_week: 4, end_week: 6, r#type: 2 });
        assert_eq!(r[2], WeekSegment { start_week: 9, end_week: 9, r#type: 0 });
    }

    #[test]
    fn single_week_stays_single() {
        let r = merge_weeks(vec![7]);
        assert_eq!(r, vec![WeekSegment { start_week: 7, end_week: 7, r#type: 0 }]);
    }
}
