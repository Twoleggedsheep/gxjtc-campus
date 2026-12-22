//! CLI：Campus —— 纯课表核心命令行工具（兼容 WakeUp 课程表 6.4.0 课表数据与备份格式）。
//!
//! 用法示例：
//!   Campus init --data campus.json
//!   Campus add-course --data campus.json --name 高数 --weekday 1 --start 1 --end 2 \
//!       --weeks 1-16 --room A101 --teacher 张三
//!   Campus list --data campus.json --table 1
//!   Campus today --data campus.json --date 2026-12-18
//!   Campus week --data campus.json --date 2026-12-18
//!   Campus delete-week --data campus.json --detail 1 --week 3
//!   Campus export --data campus.json --out backup.txt
//!   Campus import --data campus.json --in backup.txt

use std::collections::HashMap;
use campus::backup::{export_rows, import_rows};
use campus::date::{today, Date};
use campus::time_utils::{date_of_week_day, week_of};
use campus::week_merge::WeekSegment;
use campus::{CourseBase, CourseEdit, Store, TableCompat, TimeDetail, TimeTableCompat};

fn arg(args: &[String], key: &str) -> Option<String> {
    args.iter()
        .position(|a| a == key)
        .and_then(|i| args.get(i + 1).cloned())
}

fn need(args: &[String], key: &str) -> String {
    arg(args, key).unwrap_or_else(|| {
        eprintln!("缺少参数 {key}");
        std::process::exit(2)
    })
}

/// 解析 "1-16,18" 为周次列表。
fn parse_weeks(s: &str) -> Vec<i32> {
    let mut out = Vec::new();
    for part in s.split(',') {
        let p = part.trim();
        if p.is_empty() {
            continue;
        }
        if let Some((a, b)) = p.split_once('-') {
            if let (Ok(a), Ok(b)) = (a.trim().parse::<i32>(), b.trim().parse::<i32>()) {
                for w in a..=b {
                    out.push(w);
                }
            }
        } else if let Ok(w) = p.parse::<i32>() {
            out.push(w);
        }
    }
    out
}

fn format_segments(segs: &[WeekSegment]) -> String {
    segs.iter()
        .map(|s| {
            let t = match s.r#type {
                1 => "单",
                2 => "双",
                _ => "",
            };
            if s.start_week == s.end_week {
                format!("{}{}", s.start_week, t)
            } else {
                format!("{}-{}{}", s.start_week, s.end_week, t)
            }
        })
        .collect::<Vec<_>>()
        .join(",")
}

fn next_id(store: &Store) -> i32 {
    store
        .data
        .courses
        .iter()
        .map(|c| c.id)
        .max()
        .unwrap_or(0)
        + 1
}

fn print_course(c: &campus::CourseBean, time_details: &[TimeDetail]) {
    let (start, end) = Store::new().course_time_range(c, time_details);
    let seg = match c.r#type {
        1 => format!("{}-{}单", c.start_week, c.end_week),
        2 => format!("{}-{}双", c.start_week, c.end_week),
        _ if c.start_week == c.end_week => format!("{}", c.start_week),
        _ => format!("{}-{}", c.start_week, c.end_week),
    };
    println!(
        "第{}周 周{} 第{}-{}节 {} ({}-{}) {}{} [{}]",
        seg,
        c.day,
        c.start_node,
        c.start_node + c.step - 1,
        c.course_name,
        start,
        end,
        if c.room.is_empty() { String::new() } else { format!(" @{}", c.room) },
        if c.teacher.is_empty() { String::new() } else { format!(" {}", c.teacher) },
        if c.own_time { "自定义时间" } else { "节次" }
    );
}

fn cmd_init(args: &[String]) {
    let data_path = need(args, "--data");
    let mut store = Store::new();
    // 默认课表 + 默认作息（对齐 TimeTableDao.initTimeTable 的 12 节常见作息）
    let table = TableCompat {
        id: 1,
        table_name: "我的课表".into(),
        start_date: "2026-9-2".into(),
        max_week: 20,
        nodes: 12,
        time_table: 1,
        ..Default::default()
    };
    let tt = TimeTableCompat {
        id: 1,
        name: "默认作息".into(),
        same_len: true,
        course_len: 45,
        same_break_len: false,
        the_break_len: 10,
    };
    let times = vec![
        ("08:00", "08:45"), ("08:55", "09:40"), ("10:00", "10:45"), ("10:55", "11:40"),
        ("14:00", "14:45"), ("14:55", "15:40"), ("16:00", "16:45"), ("16:55", "17:40"),
        ("18:30", "19:15"), ("19:25", "20:10"), ("20:20", "21:05"), ("21:15", "22:00"),
    ];
    for (i, (s, e)) in times.iter().enumerate() {
        store.data.time_details.push(TimeDetail {
            node: (i + 1) as i32,
            start_time: s.to_string(),
            end_time: e.to_string(),
            time_table: 1,
        });
    }
    store.data.time_tables.push(tt);
    store.data.tables.push(table);
    store.save(&data_path).expect("保存失败");
    println!("已初始化数据文件：{data_path}");
}

fn cmd_add_course(args: &[String]) {
    let data_path = need(args, "--data");
    let mut store = Store::load(&data_path).expect("读取数据失败");
    let id = next_id(&store);
    let name = need(args, "--name");
    let weekday: i32 = arg(args, "--weekday").and_then(|v| v.parse().ok()).unwrap_or(1);
    let start_node: i32 = arg(args, "--start").and_then(|v| v.parse().ok()).unwrap_or(1);
    let end_node: i32 = arg(args, "--end").and_then(|v| v.parse().ok()).unwrap_or(start_node);
    let weeks_raw = arg(args, "--weeks").unwrap_or_else(|| "1-16".into());
    let weeks = parse_weeks(&weeks_raw);
    let table_id: i32 = arg(args, "--table").and_then(|v| v.parse().ok()).unwrap_or(1);
    if weekday < 1 || weekday > 7 {
        eprintln!("weekday 需在 1-7");
        std::process::exit(2);
    }
    if end_node < start_node {
        eprintln!("end 不能小于 start");
        std::process::exit(2);
    }
    let base = CourseBase {
        id,
        course_name: name.clone(),
        color: arg(args, "--color").unwrap_or_else(|| "#FF5722".into()),
        table_id,
        note: arg(args, "--note").unwrap_or_default(),
        credit: arg(args, "--credit").and_then(|v| v.parse().ok()).unwrap_or(0.0),
    };
    let edit = CourseEdit {
        id,
        day: weekday,
        room: arg(args, "--room").unwrap_or_default(),
        teacher: arg(args, "--teacher").unwrap_or_default(),
        start_node,
        end_node,
        start_week: weeks.first().copied().unwrap_or(1),
        end_week: weeks.last().copied().unwrap_or(16),
        week_list: weeks.clone(),
        r#type: 0,
        table_id,
        level: 0,
        own_time: false,
        start_time: arg(args, "--start-time").unwrap_or_default(),
        end_time: arg(args, "--end-time").unwrap_or_default(),
        course_note: String::new(),
        course_name: name,
        color: base.color.clone(),
        note: base.note.clone(),
        credit: base.credit,
        week_notes: HashMap::new(),
        source: 0,
        label: 4,
    };
    let details = campus::week_merge::expand_edit_to_details(&edit);
    store.data.courses.push(base);
    store.data.details.extend(details);
    store.save(&data_path).expect("保存失败");
    println!("已添加课程 id={id}，共生成 {} 条周次明细", store.data.details.len());
}

fn cmd_list(args: &[String]) {
    let data_path = need(args, "--data");
    let store = Store::load(&data_path).expect("读取数据失败");
    let table_id: i32 = arg(args, "--table").and_then(|v| v.parse().ok()).unwrap_or(1);
    let times = store.effective_time_details(table_id);
    for d in store.data.details.iter().filter(|d| d.table_id == table_id) {
        let base = store
            .data
            .courses
            .iter()
            .find(|c| c.id == d.id)
            .cloned()
            .unwrap_or_default();
        let mut b = campus::merge_course(&base, d);
        b.id = d.id;
        print_course(&b, &times);
    }
}

fn cmd_today(args: &[String]) {
    let data_path = need(args, "--data");
    let store = Store::load(&data_path).expect("读取数据失败");
    let date = arg(args, "--date")
        .and_then(|s| Date::parse(&s))
        .unwrap_or_else(today);
    let table_id: i32 = arg(args, "--table").and_then(|v| v.parse().ok()).unwrap_or(1);
    let table = store.table_by_id(table_id).cloned().unwrap_or_default();
    let times = store.effective_time_details(table_id);
    let week = match Date::parse(&table.start_date) {
        Some(s) => {
            let _ = s;
            week_of(&table.start_date, date)
        }
        None => 0,
    };
    println!(
        "{}（周{}）第 {} 周 | 课表：{}",
        date.format(),
        date.weekday(),
        week,
        table.table_name
    );
    for c in store.day_courses(table_id, &table.start_date, date, date.weekday()) {
        print_course(&c, &times);
    }
}

fn cmd_week(args: &[String]) {
    let data_path = need(args, "--data");
    let store = Store::load(&data_path).expect("读取数据失败");
    let date = arg(args, "--date")
        .and_then(|s| Date::parse(&s))
        .unwrap_or_else(today);
    let table_id: i32 = arg(args, "--table").and_then(|v| v.parse().ok()).unwrap_or(1);
    let table = store.table_by_id(table_id).cloned().unwrap_or_default();
    let week = week_of(&table.start_date, date);
    println!("第 {} 周（基准日 {}）", week, date.format());
    for day in 1..=7 {
        let d = date_of_week_day(&table.start_date, week, day);
        let courses = store.day_courses(table_id, &table.start_date, date, day);
        println!(
            "周{} {}：{}",
            day,
            d,
            courses
                .iter()
                .map(|c| c.course_name.clone())
                .collect::<Vec<_>>()
                .join(" / ")
        );
    }
}

fn cmd_delete_week(args: &[String]) {
    let data_path = need(args, "--data");
    let mut store = Store::load(&data_path).expect("读取数据失败");
    let detail: i32 = arg(args, "--detail").and_then(|v| v.parse().ok()).unwrap_or(0);
    let week: i32 = need(args, "--week").parse().unwrap_or(1);
    if let Some(idx) = store.data.details.iter().position(|d| d.id == detail) {
        store.delete_detail_this_week(idx, week);
        store.save(&data_path).expect("保存失败");
        println!("已删除课程 {detail} 的第 {week} 周");
    } else {
        eprintln!("未找到课程明细 {detail}");
        std::process::exit(1);
    }
}

fn cmd_export(args: &[String]) {
    let data_path = need(args, "--data");
    let out = need(args, "--out");
    let store = Store::load(&data_path).expect("读取数据失败");
    let table = store
        .data
        .tables
        .first()
        .cloned()
        .unwrap_or_default();
    let tt = store
        .data
        .time_tables
        .iter()
        .find(|t| t.id == table.time_table)
        .cloned()
        .unwrap_or_default();
    let times = store.time_details_of(table.time_table);
    let text = export_rows(&tt, &times, &table, &store.data.courses, &store.data.details);
    std::fs::write(&out, text).expect("写入失败");
    println!("已导出备份：{out}");
}

fn cmd_import(args: &[String]) {
    let data_path = need(args, "--data");
    let input = need(args, "--in");
    let mut store = Store::load(&data_path).expect("读取数据失败");
    let text = std::fs::read_to_string(&input).expect("读取备份失败");
    let backup = import_rows(&text).expect("备份格式无效");
    store.apply_backup(&backup);
    store.save(&data_path).expect("保存失败");
    println!("导入完成：课表「{}」共 {} 条课程明细", backup.table.table_name, backup.details.len());
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 2 {
        eprintln!("用法: Campus <init|add-course|list|today|week|delete-week|export|import> ...");
        std::process::exit(2);
    }
    match args[1].as_str() {
        "init" => cmd_init(&args),
        "add-course" => cmd_add_course(&args),
        "list" => cmd_list(&args),
        "today" => cmd_today(&args),
        "week" => cmd_week(&args),
        "delete-week" => cmd_delete_week(&args),
        "export" => cmd_export(&args),
        "import" => cmd_import(&args),
        other => {
            eprintln!("未知子命令：{other}");
            std::process::exit(2);
        }
    }
}
