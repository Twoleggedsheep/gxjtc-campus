//! Campus 课表存储层：以本地 JSON 文件持久化课表、课程与作息数据，兼容 WakeUp 6.4.0 备份结构。

use crate::date::Date;
use crate::model::*;
use crate::time_utils::{valid_time_range, week_of_local};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct AppData {
    pub courses: Vec<CourseBase>,
    pub details: Vec<CourseDetail>,
    pub time_tables: Vec<TimeTableCompat>,
    pub time_details: Vec<TimeDetail>,
    pub tables: Vec<TableCompat>,
}

#[derive(Debug, Default)]
pub struct Store {
    pub data: AppData,
}

impl Store {
    pub fn new() -> Self {
        Store { data: AppData::default() }
    }

    pub fn load(path: &str) -> std::io::Result<Self> {
        let s = std::fs::read_to_string(path)?;
        let data: AppData = serde_json::from_str(&s)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
        Ok(Store { data })
    }

    pub fn save(&self, path: &str) -> std::io::Result<()> {
        let s = serde_json::to_string_pretty(&self.data)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::Other, e))?;
        std::fs::write(path, s)
    }

    // ---------- 课程 ----------

    pub fn list_courses(&self) -> Vec<CourseBean> {
        self.data
            .details
            .iter()
            .map(|d| {
                let base = self
                    .data
                    .courses
                    .iter()
                    .find(|c| c.id == d.id)
                    .cloned()
                    .unwrap_or_default();
                merge_course(&base, d)
            })
            .collect()
    }

    pub fn insert_base(&mut self, base: CourseBase) {
        self.data.courses.retain(|c| c.id != base.id);
        self.data.courses.push(base);
    }

    pub fn insert_detail(&mut self, detail: CourseDetail) {
        self.data.details.push(detail);
    }

    /// 等价 `CourseDao.deleteCourseDetail(id)`：删除该课程的全部明细。
    pub fn delete_course(&mut self, id: i32) {
        self.data.details.retain(|d| d.id != id);
        self.data.courses.retain(|c| c.id != id);
    }

    /// 等价 `CourseDao.coverImport(List<CourseBaseBean>, List<CourseDetailBean>)`：
    /// 按 tableId 清空旧课程后导入。
    pub fn cover_import(&mut self, bases: Vec<CourseBase>, details: Vec<CourseDetail>) {
        if let Some(first) = details.first() {
            let table_id = first.table_id;
            self.data.details.retain(|d| d.table_id != table_id);
            self.data.courses.retain(|c| c.table_id != table_id);
        }
        self.data.courses.extend(bases);
        self.data.details.extend(details);
    }

    /// 等价 `CourseDao.deleteCourseDetailThisWeek(courseDetailBean, week)`：
    /// - startWeek==endWeek：删整条；
    /// - week==startWeek：startWeek += (type==0?1:2)；
    /// - week==endWeek：endWeek -= (type==0?1:2)；
    /// - 中间周：拆成 [start, week-step] 与 [week+step, end] 两条同 content 的明细。
    pub fn delete_detail_this_week(&mut self, idx: usize, week: i32) {
        if idx >= self.data.details.len() {
            return;
        }
        let d = self.data.details[idx].clone();
        if d.start_week == d.end_week {
            self.data.details.remove(idx);
            return;
        }
        let step = if d.r#type == 0 { 1 } else { 2 };
        if week == d.start_week {
            self.data.details[idx].start_week = week + step;
        } else if week == d.end_week {
            self.data.details[idx].end_week = week - step;
        } else {
            let mut left = d.clone();
            left.end_week = week - step;
            let mut right = d.clone();
            right.start_week = week + step;
            self.data.details[idx] = left;
            self.data.details.push(right);
        }
    }

    /// 查询某周某天显示的课程，等价 `CourseDao.OooOo0O(day, week, type, tableId)`。
    pub fn courses_for_day(&self, table_id: i32, day: i32, week: i32) -> Vec<CourseBean> {
        let week_type = if week % 2 == 0 { 2 } else { 1 };
        self.list_courses()
            .into_iter()
            .filter(|c| {
                c.table_id == table_id
                    && c.day == day
                    && c.in_week(week)
                    && (c.r#type == 0 || c.r#type == week_type)
            })
            .collect()
    }

    /// 当前周次课程视图：返回按开始节点排序的当天课程。
    pub fn day_courses(
        &self,
        table_id: i32,
        start_date: &str,
        today: Date,
        day: i32,
    ) -> Vec<CourseBean> {
        let start = match Date::parse(start_date) {
            Some(s) => s,
            None => return vec![],
        };
        let week = week_of_local(start, today);
        let mut out = self.courses_for_day(table_id, day, week);
        out.sort_by_key(|c| c.start_node);
        out
    }

    // ---------- 作息时间表 ----------

    /// 取某课表的生效作息节点：table.time_table 为 0（备份导出时原版固定写 0）时
    /// 回退到第一张作息表。
    pub fn effective_time_details(&self, table_id: i32) -> Vec<TimeDetail> {
        let tt = self.table_by_id(table_id).map(|t| t.time_table).unwrap_or(0);
        let tt = if tt > 0 && self.data.time_details.iter().any(|t| t.time_table == tt) {
            tt
        } else {
            self.data
                .time_tables
                .first()
                .map(|t| t.id)
                .or_else(|| self.data.time_details.first().map(|t| t.time_table))
                .unwrap_or(1)
        };
        self.time_details_of(tt)
    }

    pub fn time_details_of(&self, time_table: i32) -> Vec<TimeDetail> {
        let mut v: Vec<TimeDetail> = self
            .data
            .time_details
            .iter()
            .filter(|t| t.time_table == time_table)
            .cloned()
            .collect();
        v.sort_by_key(|t| t.node);
        v
    }

    /// 课程对应的开始/结束时间，等价 `o000oOoO.OooOOoo`。
    pub fn course_time_range(
        &self,
        course: &CourseBean,
        time_details: &[TimeDetail],
    ) -> (String, String) {
        if course.own_time {
            return (course.start_time.clone(), course.end_time.clone());
        }
        let start = time_details
            .iter()
            .find(|t| t.node == course.start_node)
            .map(|t| t.start_time.clone())
            .unwrap_or_else(|| "00:00".into());
        let end_node = course.start_node + course.step - 1;
        let end = time_details
            .iter()
            .find(|t| t.node == end_node)
            .map(|t| t.end_time.clone())
            .unwrap_or_else(|| "00:00".into());
        (start, end)
    }

    pub fn update_detail(&mut self, detail: CourseDetail) -> bool {
        if let Some(d) = self.data.details.iter_mut().find(|d| d.id == detail.id) {
            *d = detail;
            true
        } else {
            false
        }
    }

    pub fn update_base(&mut self, base: CourseBase) -> bool {
        if let Some(c) = self.data.courses.iter_mut().find(|c| c.id == base.id) {
            *c = base;
            true
        } else {
            false
        }
    }

    /// 周视图统计：返回本周(按 today 计算)每天课程数。
    pub fn week_overview(&self, table_id: i32, start_date: &str, today: Date) -> HashMap<i32, usize> {
        let mut map = HashMap::new();
        for day in 1..=7 {
            map.insert(day, self.day_courses(table_id, start_date, today, day).len());
        }
        map
    }

    /// 导入一份 5 行备份并写入存储（覆盖对应 table 的课程与配置）。
    pub fn apply_backup(&mut self, b: &crate::backup::ImportedBackup) {
        // 作息时间表
        self.data.time_tables.retain(|t| t.id != b.time_table.id);
        self.data.time_tables.push(b.time_table.clone());
        self.data.time_details.retain(|t| t.time_table != b.time_table.id);
        self.data.time_details.extend(b.time_details.clone());
        // 表配置
        self.data.tables.retain(|t| t.id != b.table.id);
        self.data.tables.push(b.table.clone());
        // 课程
        if let Some(first) = b.details.first() {
            let tid = first.table_id;
            self.data.details.retain(|d| d.table_id != tid);
            self.data.courses.retain(|c| c.table_id != tid);
        }
        self.data.courses.extend(b.bases.iter().cloned());
        self.data.details.extend(b.details.iter().cloned());
    }

    pub fn table_by_id(&self, id: i32) -> Option<&TableCompat> {
        self.data.tables.iter().find(|t| t.id == id)
    }
}

pub fn valid_times(start: &str, end: &str) -> bool {
    valid_time_range(start, end)
}
