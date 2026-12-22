package com.campus.schedule.portal

data class PortalService(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val enableScheduleSync: Boolean = false,
    val preferDesktopMode: Boolean = false,
)

/** 广西交通职业技术学院一站式服务平台与常用校内入口（2026-12-22 实测验证）。 */
object CampusPortalCatalog {
    const val SCHOOL_NAME = "广西交通职业技术学院"
    const val HOME_URL = "https://ais.gxjtc.edu.cn/ais/home"

    val HOME_SERVICE = PortalService(
        id = "home",
        title = "一站式服务平台",
        subtitle = "校内全部服务与统一认证登录",
        url = HOME_URL,
        enableScheduleSync = true,
    )

    val SYNC_SCHEDULE_SERVICE = PortalService(
        id = "my_schedule",
        title = "我的课表",
        subtitle = "一站式课表页与整学期实时同步",
        url = "https://ais.gxjtc.edu.cn/ais/workflow_details_jw?id=jiaowu/1",
        enableScheduleSync = true,
    )

    val NETWORK_REPAIR_SERVICE = PortalService(
        id = "network_repair",
        title = "网络报修",
        subtitle = "后勤管理处 · 校园网与宿舍网络报修",
        url = "https://ais.gxjtc.edu.cn/ais/workflow_detail?external_type=custom_workflow&flow_id=nbx/1",
    )

    /** 核心 6 项高频服务（2×3 卡片布局）。 */
    val PRIMARY_SERVICES = listOf(
        PortalService(
            id = "grades",
            title = "我的成绩",
            subtitle = "查询各学期课程成绩与学分",
            url = "https://ais.gxjtc.edu.cn/ais/workflow_details_jw?id=jiaowu/12",
        ),
        PortalService(
            id = "dorm_power",
            title = "宿舍用电",
            subtitle = "公寓电费余额与用电记录查询",
            url = "https://dfcx.gxjzy.com/",
        ),
        PortalService(
            id = "student_leave",
            title = "学生请假",
            subtitle = "在线提交与查看请假审批进度",
            url = "https://ais.gxjtc.edu.cn/ais/workflow_detail?external_type=delegated_process&flow_id=TONGDA_OA:bpm/60",
        ),
        NETWORK_REPAIR_SERVICE,
        PortalService(
            id = "jwgl",
            title = "教务管理",
            subtitle = "青果教务系统（支持同步学期课表）",
            url = "https://jw.gxjzy.com/web_cas_login_jwgl.aspx",
            enableScheduleSync = true,
            preferDesktopMode = true,
        ),
        SYNC_SCHEDULE_SERVICE,
    )

    val EXTRA_SERVICES = listOf(
        PortalService(
            id = "repair_web",
            title = "网上报修平台",
            subtitle = "独立报修系统（nbx.gxjzy.com）",
            url = "https://nbx.gxjzy.com/",
        ),
        PortalService(
            id = "course_select",
            title = "选课系统",
            subtitle = "学期选课与退补选",
            url = "https://xsxk.gxjzy.com/",
            enableScheduleSync = true,
        ),
        PortalService(
            id = "attendance",
            title = "考勤系统",
            subtitle = "课堂考勤记录查询",
            url = "https://kqxt.ais.gxjtc.edu.cn/",
        ),
        PortalService(
            id = "teaching_eval",
            title = "教学测评",
            subtitle = "学期课程与教师评教",
            url = "https://jxcp.gxjtc.edu.cn/",
        ),
    )
}
