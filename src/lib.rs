//! Campus：纯课表核心库（兼容 WakeUp 课程表 6.4.0 数据结构与 5 行备份格式）。
//!
//! 仅聚焦课表本身（课程、周次、作息、单周调整与课表备份导入导出），不包含闹钟、主题渲染、桌面小组件等非课表功能。
//!
//! 模块：
//! - [`model`]：课表数据模型与展示视图（字段与 JSON 名完全兼容 WakeUp 6.4.0）
//! - [`date`]：无依赖的日期工具（civil days 算法）
//! - [`time_utils`]：周次计算、日期换算、时间加减
//! - [`week_merge`]：周次列表合并 / 拆分，编辑视图 <-> 明细
//! - [`store`]：课表本地存储（JSON 持久化）
//! - [`backup`]：兼容原版的 5 行 JSON 课表备份导入导出

pub mod backup;
pub mod date;
pub mod model;
pub mod store;
pub mod time_utils;
pub mod week_merge;

pub use backup::{export_merged_json, export_rows, import_rows, ImportedBackup};
pub use model::*;
pub use store::Store;
pub use week_merge::{detail_to_edit, expand_edit_to_details, merge_weeks, WeekSegment};
