export const ROLE_LABEL = { ADMIN: '教务管理员', TEACHER: '授课教师', STUDENT: '本科生' };

export const state = {
  pageRevision: 0,
  session: null,
  csrf: '',
  etag: '',
  tab: '',
  portalData: null,
  countdownTimer: null,
  portalTimer: null,
  notifTimer: null,
  notifications: { items: [], unreadCount: 0 },

  // 学生端状态
  stuFilter: defaultFilter(),
  stuViewMode: 'accordion', // 'accordion' | 'cards'
  expandedGroups: new Set(),
  stuCatalog: null,
  stuEnrollments: null,
  stuPlan: null,
  showDraftOverlay: true,

  // 教师端状态
  teacherData: null,

  // 管理员状态
  adminStats: null,
  adminCourses: null,
  adminCourseQ: '',
  adminUsers: null,
  adminUserFilter: { role: '', status: '', q: '' },
  adminRequests: null,
  adminReqStatus: '',
  adminBatches: null,
  adminTerm: null,
  adminLogs: null,
  adminLogFilter: { operator: '', action: '', result: '' }
};

export function defaultFilter() {
  return {q:'',state:'all',scope:'all',category:'',replacement:'',hideCompleted:false};
}
