//! Campus 课表数据模型：完整保留 WakeUp 课程表 6.4.0 的 JSON 字段结构以确保双向备份兼容。

use serde::{Deserialize, Serialize};
use std::collections::HashMap;

/// 课程基础信息（对应 `CourseBaseBean`）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct CourseBase {
    pub id: i32,
    pub course_name: String,
    pub color: String,
    pub table_id: i32,
    pub note: String,
    pub credit: f32,
}

/// 课程明细（对应 `CourseDetailBean`），一条明细代表一段周次内的上课安排。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct CourseDetail {
    pub id: i32,
    pub day: i32,
    pub room: String,
    pub teacher: String,
    pub start_node: i32,
    pub step: i32,
    pub start_week: i32,
    pub end_week: i32,
    /// 0=全周 1=单周 2=双周
    pub r#type: i32,
    pub table_id: i32,
    pub level: i32,
    pub own_time: bool,
    pub start_time: String,
    pub end_time: String,
    pub course_note: String,
    pub week_notes: HashMap<String, String>,
    pub source: i32,
    #[serde(default = "default_label")]
    pub label: i32,
}

pub fn default_label() -> i32 {
    4
}

/// 课程编辑聚合（对应 `CourseEditBean`：一门课 + 一个时间块的合并视图）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct CourseEdit {
    pub id: i32,
    pub day: i32,
    pub room: String,
    pub teacher: String,
    pub start_node: i32,
    pub end_node: i32,
    pub start_week: i32,
    pub end_week: i32,
    pub week_list: Vec<i32>,
    pub r#type: i32,
    pub table_id: i32,
    pub level: i32,
    pub own_time: bool,
    pub start_time: String,
    pub end_time: String,
    pub course_note: String,
    /// 课程名/颜色/学分等基础信息（编辑页持有 CourseBaseBean）。
    pub course_name: String,
    pub color: String,
    pub note: String,
    pub credit: f32,
    pub week_notes: HashMap<String, String>,
    pub source: i32,
    pub label: i32,
}

/// 时间节点（对应 `TimeDetailBean`）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct TimeDetail {
    pub node: i32,
    pub start_time: String,
    pub end_time: String,
    pub time_table: i32,
}

/// 作息时间表配置（对应 `TimeTableCompat`）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct TimeTableCompat {
    pub id: i32,
    pub name: String,
    pub same_len: bool,
    pub course_len: i32,
    pub same_break_len: bool,
    pub the_break_len: i32,
}

/// 课表配置（对应 `TableCompat`）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase", default)]
pub struct TableCompat {
    pub id: i32,
    pub table_name: String,
    pub school: String,
    pub start_date: String,
    pub max_week: i32,
    pub nodes: i32,
    pub show_time: bool,
    pub show_sat: bool,
    pub show_sun: bool,
    pub show_other_week_course: bool,
    pub sunday_first: bool,
    pub background: String,
    pub tid: String,
    #[serde(rename = "type")]
    pub r#type: i32,
    pub time_table: i32,
    pub item_height: i32,
    pub item_alpha: i32,
    pub item_text_size: i32,
    pub text_color: i32,
    pub course_text_color: i32,
    pub stroke_color: i32,
    pub widget_item_height: i32,
    pub widget_item_alpha: i32,
    pub widget_item_text_size: i32,
    pub widget_text_color: i32,
    pub widget_course_text_color: i32,
    pub widget_stroke_color: i32,
    pub update_time: i64,
}

impl Default for TableCompat {
    fn default() -> Self {
        Self {
            id: 0,
            table_name: "未命名".into(),
            school: String::new(),
            start_date: "2026-9-2".into(),
            max_week: 20,
            nodes: 20,
            show_time: true,
            show_sat: true,
            show_sun: true,
            show_other_week_course: true,
            sunday_first: false,
            background: String::new(),
            tid: String::new(),
            r#type: 0,
            time_table: 0,
            item_height: 100,
            item_alpha: 200,
            item_text_size: 16,
            text_color: 0,
            course_text_color: 0xffffffffu32 as i32,
            stroke_color: 0xffccccccu32 as i32,
            widget_item_height: 100,
            widget_item_alpha: 200,
            widget_item_text_size: 16,
            widget_text_color: 0,
            widget_course_text_color: 0xffffffffu32 as i32,
            widget_stroke_color: 0xffccccccu32 as i32,
            update_time: 0,
        }
    }
}

/// 展示层课程视图：基础信息 + 明细（合并后的 23 字段 JSON）。
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct CourseBean {
    pub id: i32,
    pub color: String,
    pub course_name: String,
    pub course_note: String,
    pub credit: f32,
    pub day: i32,
    pub end_time: String,
    pub end_week: i32,
    pub label: i32,
    pub level: i32,
    pub note: String,
    pub own_time: bool,
    pub room: String,
    pub source: i32,
    pub start_node: i32,
    pub start_time: String,
    pub start_week: i32,
    pub step: i32,
    pub table_id: i32,
    pub teacher: String,
    pub r#type: i32,
    pub week_notes: HashMap<String, String>,
}

/// 把基础信息与明细合并成展示视图（等价 `CourseBean(CourseBaseBean, CourseDetailBean)`）。
pub fn merge_course(base: &CourseBase, detail: &CourseDetail) -> CourseBean {
    CourseBean {
        id: detail.id,
        color: base.color.clone(),
        course_name: base.course_name.clone(),
        course_note: detail.course_note.clone(),
        credit: base.credit,
        day: detail.day,
        end_time: detail.end_time.clone(),
        end_week: detail.end_week,
        label: detail.label,
        level: detail.level,
        note: base.note.clone(),
        own_time: detail.own_time,
        room: detail.room.clone(),
        source: detail.source,
        start_node: detail.start_node,
        start_time: detail.start_time.clone(),
        start_week: detail.start_week,
        step: detail.step,
        table_id: detail.table_id,
        teacher: detail.teacher.clone(),
        r#type: detail.r#type,
        week_notes: detail.week_notes.clone(),
    }
}

impl CourseBean {
    /// 等价 `CourseBean.inWeek(week)`：判断本周是否显示。
    pub fn in_week(&self, week: i32) -> bool {
        if self.start_week > week || self.end_week < week {
            return false;
        }
        match self.r#type {
            1 => week % 2 == 1 || (week == self.start_week && week == self.end_week),
            2 => week % 2 == 0 || (week == self.start_week && week == self.end_week),
            _ => true,
        }
    }
}
