//! Campus 课表备份导入导出：完整兼容 WakeUp 6.4.0 的 5 行 JSON 备份格式。
//!
//! 备份文件为 5 行文本，每行一个 JSON 值：
//! 1. TimeTableCompat
//! 2. Vec<TimeDetail>
//! 3. TableCompat
//! 4. Vec<CourseBase>
//! 5. Vec<CourseDetail>
//!
//! 注意：导出时 `TableCompat.timeTable` 固定写 0（原版行为），导入时以该行内容为准。

use crate::model::*;
use std::collections::HashMap;

/// 生成 5 行 JSON 备份文本。
pub fn export_rows(
    time_table: &TimeTableCompat,
    time_details: &[TimeDetail],
    table: &TableCompat,
    bases: &[CourseBase],
    details: &[CourseDetail],
) -> String {
    let mut table = table.clone();
    table.time_table = 0; // 原版 getTableCompat 固定传 0
    let lines = [
        serde_json::to_string(time_table).unwrap(),
        serde_json::to_string(time_details).unwrap(),
        serde_json::to_string(&table).unwrap(),
        serde_json::to_string(bases).unwrap(),
        serde_json::to_string(details).unwrap(),
    ];
    lines.join("\n")
}

/// 导入结果。
#[derive(Debug)]
pub struct ImportedBackup {
    pub time_table: TimeTableCompat,
    pub time_details: Vec<TimeDetail>,
    pub table: TableCompat,
    pub bases: Vec<CourseBase>,
    pub details: Vec<CourseDetail>,
}

/// 解析 5 行备份文本。label 缺失时置 4（对应 `OooOOO0` 的判空逻辑）。
pub fn import_rows(text: &str) -> Result<ImportedBackup, String> {
    let lines: Vec<&str> = text.lines().filter(|l| !l.trim().is_empty()).collect();
    if lines.len() < 5 {
        return Err(format!("备份行数不足：需要 5 行，实际 {}", lines.len()));
    }
    let time_table: TimeTableCompat =
        serde_json::from_str(lines[0]).map_err(|e| format!("第1行作息表解析失败: {e}"))?;
    let time_details: Vec<TimeDetail> =
        serde_json::from_str(lines[1]).map_err(|e| format!("第2行时间节点解析失败: {e}"))?;
    let table: TableCompat =
        serde_json::from_str(lines[2]).map_err(|e| format!("第3行课表配置解析失败: {e}"))?;
    let bases: Vec<CourseBase> =
        serde_json::from_str(lines[3]).map_err(|e| format!("第4行课程基础信息解析失败: {e}"))?;
    let details: Vec<CourseDetail> =
        serde_json::from_str(lines[4]).map_err(|e| format!("第5行课程明细解析失败: {e}"))?;
    Ok(ImportedBackup { time_table, time_details, table, bases, details })
}

/// 导出为按“课程基础信息合并后的展示视图”分组的 JSON（用于与其他工具互操作）。
pub fn export_merged_json(bases: &[CourseBase], details: &[CourseDetail]) -> String {
    let base_map: HashMap<i32, &CourseBase> = bases.iter().map(|b| (b.id, b)).collect();
    let merged: Vec<CourseBean> = details
        .iter()
        .map(|d| merge_course(base_map.get(&d.id).copied().unwrap_or(&CourseBase::default()), d))
        .collect();
    serde_json::to_string_pretty(&merged).unwrap()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn roundtrip() {
        let tt = TimeTableCompat { id: 1, name: "默认".into(), same_len: true, course_len: 45, same_break_len: false, the_break_len: 10 };
        let td = vec![TimeDetail { node: 1, start_time: "08:00".into(), end_time: "08:45".into(), time_table: 1 }];
        let table = TableCompat::default();
        let bases = vec![CourseBase { id: 1, course_name: "高数".into(), color: "#FF0000".into(), table_id: 1, note: "".into(), credit: 4.0 }];
        let details = vec![CourseDetail { id: 1, day: 1, room: "A101".into(), teacher: "张三".into(), start_node: 1, step: 2, start_week: 1, end_week: 16, r#type: 0, table_id: 1, label: 4, ..Default::default() }];
        let text = export_rows(&tt, &td, &table, &bases, &details);
        let imported = import_rows(&text).unwrap();
        assert_eq!(imported.time_table, tt);
        assert_eq!(imported.time_details, td);
        assert_eq!(imported.table, table);
        assert_eq!(imported.bases, bases);
        // labels default 4
        assert_eq!(imported.details[0].label, 4);
        assert_eq!(imported.details[0].start_week, 1);
    }
}
