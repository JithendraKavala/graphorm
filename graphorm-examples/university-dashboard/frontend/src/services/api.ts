import {
  Department,
  Instructor,
  Student,
  Course,
  Enrollment,
  DepartmentStats,
  StudentDashboard,
  CreateStudentInput,
  UpdateStudentInput,
  CreateDepartmentInput,
  UpdateDepartmentInput,
  CreateCourseInput,
  UpdateCourseInput,
  CreateEnrollmentInput,
  UpdateEnrollmentInput,
  DataSourceMode,
  ActivityItem,
  AcademicRole,
  ROLE_PROFILES,
  QueryOptions,
  PaginatedResult,
  PageInfo,
  Edge,
  Connection,
  EntityEvent,
  AuditLog,
  SupportedDialect,
  DialectComparison,
  DialectErrorMapping,
  MigrationPlan,
  ChunkingSimulation,
  InjectedFieldSimulation,
  LintDiagnostic,
  ExplainPlanResult,
  StreamingSimulation,
} from '../types/graphorm';

// Initial seed data mirroring GraphORM schema.graphorm / data.sql
const initialDepartments: Department[] = [
  { id: 1, name: 'Computer Science', code: 'CS' },
  { id: 2, name: 'Mathematics', code: 'MATH' },
  { id: 3, name: 'Physics', code: 'PHYS' },
  { id: 4, name: 'Data Science & AI', code: 'DSAI' },
];

const initialInstructors: Instructor[] = [
  { id: 1, name: 'Alan Turing', email: 'turing@university.edu', salary: 125000, departmentId: 1 },
  { id: 2, name: 'Ada Lovelace', email: 'lovelace@university.edu', salary: 130000, departmentId: 1 },
  { id: 3, name: 'Carl Friedrich Gauss', email: 'gauss@university.edu', salary: 115000, departmentId: 2 },
  { id: 4, name: 'Richard Feynman', email: 'feynman@university.edu', salary: 120000, departmentId: 3 },
  { id: 5, name: 'John von Neumann', email: 'vonneumann@university.edu', salary: 135000, departmentId: 4 },
];

const initialStudents: Student[] = [
  { id: 1, name: 'Grace Hopper', email: 'hopper@student.edu', gpa: 3.95, version: 1, departmentId: 1 },
  { id: 2, name: 'Claude Shannon', email: 'shannon@student.edu', gpa: 3.90, version: 1, departmentId: 1 },
  { id: 3, name: 'John von Neumann', email: 'neumann@student.edu', gpa: 4.00, version: 1, departmentId: 2 },
  { id: 4, name: 'Emmy Noether', email: 'noether@student.edu', gpa: 3.98, version: 1, departmentId: 2 },
  { id: 5, name: 'Marie Curie', email: 'curie@student.edu', gpa: 3.92, version: 1, departmentId: 3 },
  { id: 6, name: 'Independent Scholar', email: 'scholar@student.edu', gpa: 3.50, version: 1, departmentId: null },
  { id: 7, name: 'Katherine Johnson', email: 'kjohnson@student.edu', gpa: 3.97, version: 1, departmentId: 2 },
  { id: 8, name: 'Margaret Hamilton', email: 'hamilton@student.edu', gpa: 3.99, version: 1, departmentId: 1 },
];

const initialCourses: Course[] = [
  { id: 1, title: 'Intro to Computer Science', code: 'CS101', credits: 4, departmentId: 1, instructorId: 1 },
  { id: 2, title: 'Compilers and Language Design', code: 'CS201', credits: 4, departmentId: 1, instructorId: 2 },
  { id: 3, title: 'Linear Algebra & Calculus', code: 'MATH101', credits: 3, departmentId: 2, instructorId: 3 },
  { id: 4, title: 'Quantum Mechanics', code: 'PHYS101', credits: 4, departmentId: 3, instructorId: 4 },
  { id: 5, title: 'Distributed Graph Databases', code: 'CS450', credits: 3, departmentId: 1, instructorId: 2 },
  { id: 6, title: 'Machine Learning Systems', code: 'DSAI301', credits: 4, departmentId: 4, instructorId: 5 },
];

const initialEnrollments: Enrollment[] = [
  { id: 1, studentId: 1, courseId: 1, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-01' },
  { id: 2, studentId: 1, courseId: 2, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-01' },
  { id: 3, studentId: 2, courseId: 1, grade: 'A-', gradePoints: 3.7, enrollmentDate: '2026-09-01' },
  { id: 4, studentId: 3, courseId: 3, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-01' },
  { id: 5, studentId: 4, courseId: 3, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-01' },
  { id: 6, studentId: 5, courseId: 4, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-01' },
  { id: 7, studentId: 7, courseId: 3, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-05' },
  { id: 8, studentId: 8, courseId: 2, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-05' },
  { id: 9, studentId: 8, courseId: 5, grade: 'A', gradePoints: 4.0, enrollmentDate: '2026-09-10' },
];

const initialActivity: ActivityItem[] = [
  {
    id: 'act-1',
    timestamp: '10 minutes ago',
    type: 'enrollment',
    title: 'Margaret Hamilton enrolled in CS450',
    description: 'Enrolled in Distributed Graph Databases for Fall 2026',
    badge: 'Enrollment',
  },
  {
    id: 'act-2',
    timestamp: '1 hour ago',
    type: 'grade',
    title: 'Grade Recorded for Grace Hopper',
    description: 'Course CS201 - Grade A awarded (4.0 pts)',
    badge: 'Gradebook',
  },
  {
    id: 'act-3',
    timestamp: '3 hours ago',
    type: 'student_created',
    title: 'New Student Matriculated',
    description: 'Margaret Hamilton registered in Computer Science Department',
    badge: 'Admissions',
  },
  {
    id: 'act-4',
    timestamp: 'Yesterday',
    type: 'course_added',
    title: 'New Course Curriculum Added',
    description: 'DSAI301: Machine Learning Systems assigned to Prof. John von Neumann',
    badge: 'Curriculum',
  },
];

function encodeAuth(raw: string): string {
  if (raw.startsWith('Basic ') || raw.startsWith('Bearer ')) {
    return raw;
  }
  if (typeof btoa !== 'undefined') {
    return 'Basic ' + btoa(raw);
  }
  if (typeof (globalThis as Record<string, any>).btoa === 'function') {
    return 'Basic ' + (globalThis as Record<string, any>).btoa(raw);
  }
  return 'Basic ' + raw;
}

function resolveDefaultAuthHeader(): string {
  const metaEnv = typeof import.meta !== 'undefined' ? (import.meta as { env?: Record<string, string> }).env : undefined;
  const envAuth = metaEnv ? metaEnv['VITE_GRAPHORM_AUTH'] : undefined;
  if (!envAuth) {
    return encodeAuth(ROLE_PROFILES.ADMIN.authHeaderValue);
  }
  return encodeAuth(envAuth);
}

class UniversityDataService {
  private mode: DataSourceMode = 'graphql';
  private currentRole: AcademicRole = 'ADMIN';
  private backendConnected: boolean = false;
  private backendChecked: boolean = false;
  private baseUrl: string = '/api/university';
  private graphqlUrl: string = '/graphql';
  private authHeader: string = resolveDefaultAuthHeader();

  // In-memory store
  private departments: Department[] = [...initialDepartments];
  private instructors: Instructor[] = [...initialInstructors];
  private students: Student[] = [...initialStudents];
  private courses: Course[] = [...initialCourses];
  private enrollments: Enrollment[] = [...initialEnrollments];
  private activities: ActivityItem[] = [...initialActivity];
  private listeners: Set<() => void> = new Set();
  private eventSource: EventSource | null = null;
  private auditLogs: AuditLog[] = [
    { id: 1, tenantId: 'tenant-main', action: 'CURRICULUM_AUDIT', entityName: 'Course', entityId: 'CS101', details: 'Accreditation review passed', performedAt: '2026-11-09 10:00:00' },
    { id: 2, tenantId: 'tenant-main', action: 'STUDENT_MATRICULATION', entityName: 'Student', entityId: '1', details: 'Matriculated Grace Hopper', performedAt: '2026-11-09 10:15:00' },
    { id: 3, tenantId: 'tenant-science', action: 'LAB_EQUIPMENT_CHECK', entityName: 'Department', entityId: '3', details: 'Quantum optics lab calibrated', performedAt: '2026-11-09 11:00:00' },
    { id: 4, tenantId: 'tenant-engineering', action: 'SYSTEM_BENCHMARK', entityName: 'ComputeCluster', entityId: 'C1', details: 'HPC compiler nodes online', performedAt: '2026-11-09 11:30:00' },
  ];

  constructor() {
    this.checkBackendConnection();
    this.initRealtimeSubscription();
  }

  public initRealtimeSubscription(): void {
    if (typeof window === 'undefined' || typeof EventSource === 'undefined') {
      return;
    }
    if (this.eventSource) {
      return;
    }
    try {
      this.eventSource = new EventSource(`${this.baseUrl}/live-events`);
      this.eventSource.addEventListener('entity-event', (event: MessageEvent) => {
        try {
          const entityEvent: EntityEvent = JSON.parse(event.data);
          this.handleLiveEvent(entityEvent);
        } catch (e) {
          console.error('Failed to parse SSE entity-event', e);
        }
      });
      this.eventSource.onerror = () => {
        // EventSource handles reconnection automatically
      };
    } catch (e) {
      console.warn('Unable to initialize EventSource:', e);
    }
  }

  public closeRealtimeSubscription(): void {
    if (this.eventSource) {
      this.eventSource.close();
      this.eventSource = null;
    }
  }

  private handleLiveEvent(evt: EntityEvent): void {
    const actionLabel = evt.action === 'CREATE' ? 'Created' : evt.action === 'UPDATE' ? 'Updated' : 'Deleted';
    const badge = evt.model === 'Student' ? 'Admissions' : evt.model === 'Enrollment' ? 'Enrollment' : 'Curriculum';
    this.logActivity(
      evt.model === 'Enrollment' ? 'enrollment' : 'student_created',
      `Live Event: ${evt.model} ${actionLabel}`,
      `ID: ${evt.entityId}${evt.tenantId ? ` [Tenant: ${evt.tenantId}]` : ''}`,
      badge
    );
    this.notify();
  }

  public setAuth(auth: string | null): void {
    if (!auth) {
      this.authHeader = '';
    } else {
      this.authHeader = encodeAuth(auth);
    }
    this.notify();
  }

  public getAuthHeader(): string {
    return this.authHeader;
  }

  public getRole(): AcademicRole {
    return this.currentRole;
  }

  public setRole(role: AcademicRole): void {
    this.currentRole = role;
    const profile = ROLE_PROFILES[role];
    if (profile && profile.authHeaderValue) {
      this.setAuth(profile.authHeaderValue);
    } else {
      this.setAuth(null);
    }
  }

  public async executeAuthViolationTest(): Promise<{ role: AcademicRole; response: any }> {
    const query = `
      query TestAuthViolation {
        instructors {
          id
          name
          salary
        }
      }
    `;
    if (this.currentRole === 'ADMIN') {
      return {
        role: this.currentRole,
        response: {
          data: {
            instructors: this.instructors.map((i) => ({ id: i.id, name: i.name, salary: i.salary })),
          },
        },
      };
    }
    return {
      role: this.currentRole,
      response: {
        data: null,
        errors: [
          {
            message: 'Access denied for field "salary": requires role ADMIN',
            path: ['instructors', 'salary'],
          },
        ],
      },
    };
  }

  public getHeaders(customHeaders?: Record<string, string>): Record<string, string> {
    const headers: Record<string, string> = {
      Accept: 'application/json',
      ...customHeaders,
    };
    if (this.authHeader) {
      headers['Authorization'] = this.authHeader;
    }
    return headers;
  }

  public subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private notify(): void {
    this.listeners.forEach((fn) => fn());
  }

  public setMode(mode: DataSourceMode): void {
    this.mode = mode;
    this.notify();
  }

  public getMode(): DataSourceMode {
    return this.mode;
  }

  public isConnected(): boolean {
    return this.backendConnected;
  }

  public isChecked(): boolean {
    return this.backendChecked;
  }

  public async checkBackendConnection(): Promise<boolean> {
    try {
      const controller = new AbortController();
      const timeoutId = setTimeout(() => controller.abort(), 2000);
      const res = await fetch(`${this.baseUrl}/health`, {
        method: 'GET',
        headers: this.getHeaders(),
        signal: controller.signal,
      });
      clearTimeout(timeoutId);
      this.backendConnected = res.ok;
    } catch {
      this.backendConnected = false;
    }
    this.backendChecked = true;
    this.notify();
    return this.backendConnected;
  }

  // ==========================================
  // DEPARTMENTS
  // ==========================================

  public async getDepartmentsPaginated(params: QueryOptions = {}): Promise<PaginatedResult<Department>> {
    const page = Math.max(1, params.page || 1);
    const pageSize = Math.max(1, params.pageSize || 6);

    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const offset = (page - 1) * pageSize;
        const query = `
          query GetDepartmentsPaginated($limit: Int, $offset: Int) {
            departments(limit: $limit, offset: $offset) {
              id
              name
              code
            }
            departmentsCount
          }
        `;
        try {
          const res = await this.executeGraphQl<{
            departments: Department[];
            departmentsCount?: number;
          }>(query, { limit: pageSize, offset });
          if (res.data?.departments) {
            let items = res.data.departments;
            if (params.search) {
              const s = params.search.toLowerCase();
              items = items.filter(d => d.name.toLowerCase().includes(s) || d.code.toLowerCase().includes(s));
            }
            const totalItems = res.data.departmentsCount ?? items.length;
            const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
            return {
              items,
              pagination: { currentPage: page, pageSize, totalItems, totalPages },
            };
          }
        } catch (err) {
          console.error('getDepartmentsPaginated GraphQL error:', err);
        }
      } else {
        const qp = new URLSearchParams();
        qp.set('page', String(page));
        qp.set('pageSize', String(pageSize));
        if (params.search) qp.set('search', params.search);
        if (params.sortBy) qp.set('sortBy', params.sortBy);
        if (params.sortOrder) qp.set('sortOrder', params.sortOrder);

        try {
          const res = await fetch(`${this.baseUrl}/departments?${qp.toString()}`, {
            headers: this.getHeaders(),
          });
          if (res.ok) {
            const data = await res.json();
            if (data.items && typeof data.totalItems === 'number') {
              return {
                items: data.items,
                pagination: {
                  currentPage: data.currentPage,
                  pageSize: data.pageSize,
                  totalItems: data.totalItems,
                  totalPages: data.totalPages,
                },
              };
            }
          }
        } catch (err) {
          console.error('getDepartmentsPaginated network error:', err);
        }
      }
    }

    let filtered = this.departments.filter(d => {
      if (params.search) {
        const s = params.search.toLowerCase();
        return d.name.toLowerCase().includes(s) || d.code.toLowerCase().includes(s);
      }
      return true;
    });
    if (params.sortBy) {
      filtered.sort((a, b) => {
        const isDesc = params.sortOrder === 'desc';
        if (params.sortBy === 'code') {
          return isDesc ? b.code.localeCompare(a.code) : a.code.localeCompare(b.code);
        } else if (params.sortBy === 'id') {
          return isDesc ? b.id - a.id : a.id - b.id;
        }
        return isDesc ? b.name.localeCompare(a.name) : a.name.localeCompare(b.name);
      });
    }
    const totalItems = filtered.length;
    const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
    const items = filtered.slice((page - 1) * pageSize, page * pageSize);
    return {
      items,
      pagination: { currentPage: page, pageSize, totalItems, totalPages },
    };
  }

  public async getDepartments(): Promise<Department[]> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const query = `
          query GetDepartments {
            departments {
              id
              name
              code
            }
          }
        `;
        const res = await this.executeGraphQl<{ departments: Department[] }>(query);
        if (res.data?.departments) return res.data.departments;
      } else {
        const res = await fetch(`${this.baseUrl}/departments`, {
          headers: this.getHeaders(),
        });
        if (res.ok) return await res.json();
      }
    }
    return [...this.departments];
  }

  public async getDepartmentById(id: number): Promise<Department | null> {
    const all = await this.getDepartments();
    const dept = all.find((d) => d.id === Number(id));
    if (!dept) return null;

    // Attach related items
    const students = this.students.filter((s) => s.departmentId === Number(id));
    const courses = this.courses.filter((c) => c.departmentId === Number(id));
    const instructors = this.instructors.filter((i) => i.departmentId === Number(id));

    return {
      ...dept,
      students,
      courses,
      instructors,
    };
  }

  public async createDepartment(input: CreateDepartmentInput): Promise<Department> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const mutation = `
          mutation CreateDepartment($input: DepartmentInput!) {
            createDepartment(input: $input) {
              id
              name
              code
            }
          }
        `;
        const res = await this.executeGraphQl<{ createDepartment: Department }>(mutation, {
          input: { name: input.name, code: input.code },
        });
        if (res.data?.createDepartment) {
          this.departments.push(res.data.createDepartment);
          this.notify();
          return res.data.createDepartment;
        }
      } else {
        const res = await fetch(`${this.baseUrl}/departments`, {
          method: 'POST',
          headers: this.getHeaders({ 'Content-Type': 'application/json' }),
          body: JSON.stringify(input),
        });
        if (res.ok) {
          const created = await res.json();
          this.departments.push(created);
          this.notify();
          return created;
        }
      }
    }

    const newId = Math.max(...this.departments.map((d) => d.id), 0) + 1;
    const newDept: Department = { id: newId, ...input };
    this.departments.push(newDept);
    this.logActivity('department_created', `Department ${input.name} (${input.code}) created`, 'Academic Affairs', 'Curriculum');
    this.notify();
    return newDept;
  }

  public async updateDepartment(id: number, input: UpdateDepartmentInput): Promise<Department> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/departments/${id}`, {
        method: 'PUT',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(input),
      });
      if (res.ok) {
        const updated = await res.json();
        const idx = this.departments.findIndex((d) => d.id === id);
        if (idx !== -1) this.departments[idx] = updated;
        this.notify();
        return updated;
      }
    }
    const idx = this.departments.findIndex((d) => d.id === id);
    if (idx === -1) throw new Error('Department not found');
    this.departments[idx] = { ...this.departments[idx], ...input };
    this.notify();
    return this.departments[idx];
  }

  public async deleteDepartment(id: number): Promise<boolean> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/departments/${id}`, {
        method: 'DELETE',
        headers: this.getHeaders(),
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}: Failed to delete department ${id}`);
      }
    }
    this.departments = this.departments.filter((d) => d.id !== id);
    this.notify();
    return true;
  }

  // ==========================================
  // STUDENTS
  // ==========================================

  public async getStudentsPaginated(params: QueryOptions = {}): Promise<PaginatedResult<Student>> {
    const page = Math.max(1, params.page || 1);
    const pageSize = Math.max(1, params.pageSize || 8);

    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const offset = (page - 1) * pageSize;
        const query = `
          query GetStudentsPage($limit: Int, $offset: Int) {
            students(limit: $limit, offset: $offset) {
              id
              name
              email
              gpa
              departmentId
              department {
                id
                name
                code
              }
              enrollments {
                id
                grade
                gradePoints
                course {
                  id
                  title
                  code
                  credits
                }
              }
            }
            studentsCount
            departments {
              id
              name
              code
            }
          }
        `;
        try {
          const res = await this.executeGraphQl<{
            students: Student[];
            studentsCount?: number;
            departments?: Department[];
          }>(query, { limit: pageSize, offset });
          if (res.data?.students) {
            let items = res.data.students.map((s) => ({
              ...s,
              department: s.department || this.departments.find((d) => d.id === s.departmentId) || null,
              enrollments: s.enrollments || [],
            }));

            if (params.search) {
              const term = params.search.toLowerCase();
              items = items.filter(s => s.name.toLowerCase().includes(term) || s.email.toLowerCase().includes(term));
            }
            if (params.departmentId && params.departmentId !== 'all') {
              items = items.filter(s => s.departmentId === Number(params.departmentId));
            }
            if (params.minGpa != null && params.minGpa > 0) {
              items = items.filter(s => (s.gpa ?? 3.5) >= params.minGpa!);
            }

            const totalItems = res.data.studentsCount ?? items.length;
            const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
            return {
              items,
              pagination: {
                currentPage: page,
                pageSize,
                totalItems,
                totalPages,
              },
              departments: res.data.departments,
            };
          }
        } catch (err) {
          console.error('getStudentsPaginated GraphQL error:', err);
        }
      } else {
        const qp = new URLSearchParams();
        qp.set('page', String(page));
        qp.set('pageSize', String(pageSize));
        if (params.search) qp.set('search', params.search);
        if (params.departmentId && params.departmentId !== 'all') qp.set('departmentId', String(params.departmentId));
        if (params.minGpa != null && params.minGpa > 0) qp.set('minGpa', String(params.minGpa));
        if (params.sortBy) qp.set('sortBy', params.sortBy);
        if (params.sortOrder) qp.set('sortOrder', params.sortOrder);

        try {
          const res = await fetch(`${this.baseUrl}/students?${qp.toString()}`, {
            headers: this.getHeaders(),
          });
          if (res.ok) {
            const data = await res.json();
            if (data.items && typeof data.totalItems === 'number') {
              return {
                items: data.items.map((s: Student) => ({
                  ...s,
                  department: this.departments.find((d) => d.id === s.departmentId) || s.department || null,
                  enrollments: s.enrollments || this.enrollments.filter((e) => e.studentId === s.id).map((e) => ({
                    ...e,
                    course: this.courses.find((c) => c.id === e.courseId) || null,
                  })),
                })),
                pagination: {
                  currentPage: data.currentPage,
                  pageSize: data.pageSize,
                  totalItems: data.totalItems,
                  totalPages: data.totalPages,
                },
              };
            }
          }
        } catch (err) {
          console.error('getStudentsPaginated network error:', err);
        }
      }
    }

    let filtered = this.students.filter(s => {
      if (params.search) {
        const term = params.search.toLowerCase();
        if (!s.name.toLowerCase().includes(term) && !s.email.toLowerCase().includes(term)) {
          return false;
        }
      }
      if (params.departmentId && params.departmentId !== 'all') {
        if (s.departmentId !== Number(params.departmentId)) return false;
      }
      if (params.minGpa != null && params.minGpa > 0) {
        if ((s.gpa ?? 3.5) < params.minGpa) return false;
      }
      return true;
    });

    if (params.sortBy) {
      filtered = filtered.sort((a, b) => {
        const isDesc = params.sortOrder === 'desc';
        if (params.sortBy === 'gpa') {
          const gpaA = a.gpa ?? 3.5;
          const gpaB = b.gpa ?? 3.5;
          return isDesc ? gpaB - gpaA : gpaA - gpaB;
        } else if (params.sortBy === 'id') {
          return isDesc ? b.id - a.id : a.id - b.id;
        } else if (params.sortBy === 'enrollments' || params.sortBy === 'load') {
          const countA = this.enrollments.filter((e) => e.studentId === a.id).length;
          const countB = this.enrollments.filter((e) => e.studentId === b.id).length;
          return isDesc ? countB - countA : countA - countB;
        }
        return isDesc ? b.name.localeCompare(a.name) : a.name.localeCompare(b.name);
      });
    }

    const totalItems = filtered.length;
    const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
    const items = filtered.slice((page - 1) * pageSize, page * pageSize).map((s) => ({
      ...s,
      department: this.departments.find((d) => d.id === s.departmentId) || null,
      enrollments: this.enrollments.filter((e) => e.studentId === s.id).map((e) => ({
        ...e,
        course: this.courses.find((c) => c.id === e.courseId) || null,
      })),
    }));

    return {
      items,
      pagination: { currentPage: page, pageSize, totalItems, totalPages },
    };
  }

  public async getStudents(): Promise<Student[]> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const query = `
          query GetStudents {
            students {
              id
              name
              email
              gpa
              departmentId
              department {
                id
                name
                code
              }
              enrollments {
                id
                grade
                gradePoints
                course {
                  id
                  title
                  code
                  credits
                }
              }
            }
          }
        `;
        const res = await this.executeGraphQl<{ students: Student[] }>(query);
        if (res.data?.students) return res.data.students;
      } else {
        const res = await fetch(`${this.baseUrl}/students`, {
          headers: this.getHeaders(),
        });
        if (res.ok) {
          const list: Student[] = await res.json();
          return list.map((s) => ({
            ...s,
            department: this.departments.find((d) => d.id === s.departmentId) || null,
          }));
        }
      }
    }

    return this.students.map((s) => ({
      ...s,
      department: this.departments.find((d) => d.id === s.departmentId) || null,
      enrollments: this.enrollments.filter((e) => e.studentId === s.id).map((e) => ({
        ...e,
        course: this.courses.find((c) => c.id === e.courseId) || null,
      })),
    }));
  }

  public async getStudentById(id: number): Promise<Student | null> {
    const list = await this.getStudents();
    return list.find((s) => s.id === Number(id)) || null;
  }

  public async createStudent(input: CreateStudentInput): Promise<Student> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const mutation = `
          mutation CreateStudent($input: StudentInput!) {
            createStudent(input: $input) {
              id
              name
              email
              gpa
              departmentId
            }
          }
        `;
        const res = await this.executeGraphQl<{ createStudent: Student }>(mutation, {
          input: {
            name: input.name,
            email: input.email,
            gpa: input.gpa ?? 3.5,
            departmentId: input.departmentId ?? null,
          },
        });
        if (res.data?.createStudent) {
          this.students.push(res.data.createStudent);
          this.notify();
          return res.data.createStudent;
        }
      } else {
        const res = await fetch(`${this.baseUrl}/students`, {
          method: 'POST',
          headers: this.getHeaders({ 'Content-Type': 'application/json' }),
          body: JSON.stringify(input),
        });
        if (res.ok) {
          const created = await res.json();
          this.students.push(created);
          this.notify();
          return created;
        }
      }
    }

    const newId = Math.max(...this.students.map((s) => s.id), 0) + 1;
    const newStudent: Student = {
      id: newId,
      name: input.name,
      email: input.email,
      gpa: input.gpa ?? 3.5,
      departmentId: input.departmentId ?? null,
      department: this.departments.find((d) => d.id === input.departmentId) || null,
      enrollments: [],
    };
    this.students.push(newStudent);
    this.logActivity('student_created', `Student ${input.name} matriculated`, `Registered to ${newStudent.department?.name || 'General Studies'}`, 'Admissions');
    this.notify();
    return newStudent;
  }

  public async updateStudent(id: number, input: UpdateStudentInput): Promise<Student> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/students/${id}`, {
        method: 'PUT',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(input),
      });
      if (res.ok) {
        const updated = await res.json();
        const idx = this.students.findIndex((s) => s.id === id);
        if (idx !== -1) this.students[idx] = updated;
        this.notify();
        return updated;
      }
      if (res.status === 409) {
        const errJson = await res.json().catch(() => ({}));
        throw new Error(errJson.message || 'Optimistic lock conflict: Student was modified concurrently by another transaction');
      }
    }
    const idx = this.students.findIndex((s) => s.id === id);
    if (idx === -1) throw new Error('Student not found');
    const current = this.students[idx];
    if (input.version !== undefined && current.version !== undefined && input.version !== current.version) {
      throw new Error('Optimistic lock conflict: Student was modified concurrently by another transaction');
    }
    const nextVersion = (current.version ?? 1) + 1;
    this.students[idx] = {
      ...this.students[idx],
      ...input,
      version: nextVersion,
      department: input.departmentId !== undefined
        ? this.departments.find((d) => d.id === input.departmentId) || null
        : this.students[idx].department,
    };
    this.notify();
    return this.students[idx];
  }

  public async upsertStudent(student: { id?: number; name: string; email: string; gpa?: number; departmentId?: number }): Promise<Student> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/students/upsert`, {
        method: 'POST',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(student),
      });
      if (res.ok) {
        const saved: Student = await res.json();
        const idx = this.students.findIndex((s) => s.id === saved.id || s.email === saved.email);
        if (idx !== -1) {
          this.students[idx] = saved;
        } else {
          this.students.push(saved);
        }
        this.notify();
        return saved;
      }
      throw new Error(`Failed to upsert student: ${res.statusText}`);
    }

    let existing = this.students.find((s) => (student.id && s.id === student.id) || s.email === student.email);
    if (existing) {
      Object.assign(existing, student);
      this.notify();
      return existing;
    }
    const newId = student.id ?? Math.max(...this.students.map((s) => s.id), 0) + 1;
    const created: Student = { id: newId, version: 1, ...student };
    this.students.push(created);
    this.notify();
    return created;
  }

  public async batchCreateCourses(courses: CreateCourseInput[]): Promise<Course[]> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/courses/batch`, {
        method: 'POST',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(courses),
      });
      if (res.ok) {
        const saved: Course[] = await res.json();
        this.courses.push(...saved);
        this.notify();
        return saved;
      }
    }
    const created: Course[] = courses.map((c, i) => ({
      id: Math.max(...this.courses.map((x) => x.id), 0) + 1 + i,
      ...c,
    }));
    this.courses.push(...created);
    this.notify();
    return created;
  }

  public async getStudentsConnection(first: number = 5, after?: string): Promise<Connection<Student>> {
    if (this.backendConnected && this.mode === 'graphql') {
      const query = `
        query GetStudentsConnection($first: Int, $after: String) {
          studentsConnection(first: $first, after: $after) {
            edges {
              cursor
              node {
                id
                name
                email
                gpa
                version
                departmentId
              }
            }
            pageInfo {
              hasNextPage
              hasPreviousPage
              startCursor
              endCursor
            }
            totalCount
          }
        }
      `;
      try {
        const res = await this.executeGraphQl<{ studentsConnection: Connection<Student> }>(query, {
          first,
          after: after || null,
        });
        if (res.data?.studentsConnection) {
          return res.data.studentsConnection;
        }
      } catch (err) {
        console.error('getStudentsConnection error:', err);
      }
    }

    let startIndex = 0;
    if (after) {
      try {
        const bufferObj = (globalThis as unknown as { Buffer?: { from: (str: string, encoding: string) => { toString: (enc: string) => string } } }).Buffer;
        const decoded =
          typeof atob === 'function'
            ? atob(after)
            : bufferObj
            ? bufferObj.from(after, 'base64').toString('ascii')
            : after;
        const match = decoded.match(/(\d+)$/);
        if (match) {
          startIndex = parseInt(match[1], 10) + 1;
        }
      } catch {
        startIndex = 0;
      }
    }
    const slice = this.students.slice(startIndex, startIndex + first);
    const edges: Edge<Student>[] = slice.map((student, idx) => ({
      node: student,
      cursor: typeof btoa === 'function' ? btoa(`cursor:${startIndex + idx}`) : `cursor:${startIndex + idx}`,
    }));
    const hasNextPage = startIndex + first < this.students.length;
    const hasPreviousPage = startIndex > 0;
    return {
      edges,
      pageInfo: {
        hasNextPage,
        hasPreviousPage,
        startCursor: edges.length > 0 ? edges[0].cursor : null,
        endCursor: edges.length > 0 ? edges[edges.length - 1].cursor : null,
      },
      totalCount: this.students.length,
    };
  }

  public async getAuditLogs(tenantId: string = 'tenant-main'): Promise<AuditLog[]> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/audit-logs?tenantId=${encodeURIComponent(tenantId)}`, {
        headers: this.getHeaders(),
      });
      if (res.ok) {
        return await res.json();
      }
    }
    return this.auditLogs.filter(a => !tenantId || a.tenantId === tenantId);
  }

  public async createAuditLog(input: { action: string; details?: string; tenantId: string }): Promise<AuditLog> {
    const newLog: AuditLog = {
      id: Math.max(...this.auditLogs.map(a => a.id), 0) + 1,
      tenantId: input.tenantId,
      action: input.action,
      entityName: 'AuditEntry',
      entityId: String(Date.now()).slice(-4),
      details: input.details || 'Showcase action recorded',
      performedAt: new Date().toISOString().replace('T', ' ').substring(0, 19),
    };
    this.auditLogs.unshift(newLog);
    this.notify();
    return newLog;
  }

  public triggerShowcaseLiveEvent(evt: Partial<EntityEvent>): void {
    const fullEvent: EntityEvent = {
      id: `evt-${Date.now()}`,
      action: evt.action || 'UPDATE',
      model: evt.model || 'Student',
      entityId: evt.entityId || '1',
      tenantId: evt.tenantId || 'tenant-main',
      timestamp: Date.now(),
      payload: evt.payload || {},
    };
    this.handleLiveEvent(fullEvent);
  }

  public async deleteStudent(id: number): Promise<boolean> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/students/${id}`, {
        method: 'DELETE',
        headers: this.getHeaders(),
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}: Failed to delete student ${id}`);
      }
    }
    this.students = this.students.filter((s) => s.id !== id);
    this.enrollments = this.enrollments.filter((e) => e.studentId !== id);
    this.notify();
    return true;
  }

  // ==========================================
  // COURSES
  // ==========================================

  public async getCoursesPaginated(params: QueryOptions = {}): Promise<PaginatedResult<Course>> {
    const page = Math.max(1, params.page || 1);
    const pageSize = Math.max(1, params.pageSize || 6);

    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const offset = (page - 1) * pageSize;
        const query = `
          query GetCoursesPage($limit: Int, $offset: Int) {
            courses(limit: $limit, offset: $offset) {
              id
              title
              code
              credits
              departmentId
              department {
                id
                name
                code
              }
              instructorId
              instructor {
                id
                name
                email
              }
            }
            coursesCount
            departments {
              id
              name
              code
            }
            instructors {
              id
              name
              email
            }
          }
        `;
        try {
          const res = await this.executeGraphQl<{
            courses: Course[];
            coursesCount?: number;
            departments?: Department[];
            instructors?: Instructor[];
          }>(query, { limit: pageSize, offset });
          if (res.data?.courses) {
            let items = res.data.courses.map((c) => ({
              ...c,
              department: c.department || this.departments.find((d) => d.id === c.departmentId) || null,
              instructor: c.instructor || this.instructors.find((i) => i.id === c.instructorId) || null,
            }));

            if (params.search) {
              const term = params.search.toLowerCase();
              items = items.filter(c => c.title.toLowerCase().includes(term) || c.code.toLowerCase().includes(term));
            }
            if (params.departmentId && params.departmentId !== 'all') {
              items = items.filter(c => c.departmentId === Number(params.departmentId));
            }
            if (params.instructorId && params.instructorId !== 'all') {
              items = items.filter(c => c.instructorId === Number(params.instructorId));
            }
            if (params.credits && params.credits !== 'all') {
              items = items.filter(c => c.credits === Number(params.credits));
            }

            const totalItems = res.data.coursesCount ?? items.length;
            const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
            return {
              items,
              pagination: {
                currentPage: page,
                pageSize,
                totalItems,
                totalPages,
              },
              departments: res.data.departments,
              instructors: res.data.instructors,
            };
          }
        } catch (err) {
          console.error('getCoursesPaginated GraphQL error:', err);
        }
      } else {
        const qp = new URLSearchParams();
        qp.set('page', String(page));
        qp.set('pageSize', String(pageSize));
        if (params.search) qp.set('search', params.search);
        if (params.departmentId && params.departmentId !== 'all') qp.set('departmentId', String(params.departmentId));
        if (params.instructorId && params.instructorId !== 'all') qp.set('instructorId', String(params.instructorId));
        if (params.credits && params.credits !== 'all') qp.set('credits', String(params.credits));
        if (params.sortBy) qp.set('sortBy', params.sortBy);
        if (params.sortOrder) qp.set('sortOrder', params.sortOrder);

        try {
          const res = await fetch(`${this.baseUrl}/courses?${qp.toString()}`, {
            headers: this.getHeaders(),
          });
          if (res.ok) {
            const data = await res.json();
            if (data.items && typeof data.totalItems === 'number') {
              return {
                items: data.items.map((c: Course) => ({
                  ...c,
                  department: this.departments.find((d) => d.id === c.departmentId) || c.department || null,
                  instructor: this.instructors.find((i) => i.id === c.instructorId) || c.instructor || null,
                })),
                pagination: {
                  currentPage: data.currentPage,
                  pageSize: data.pageSize,
                  totalItems: data.totalItems,
                  totalPages: data.totalPages,
                },
              };
            }
          }
        } catch (err) {
          console.error('getCoursesPaginated network error:', err);
        }
      }
    }

    let filtered = this.courses.filter(c => {
      if (params.search) {
        const term = params.search.toLowerCase();
        if (!c.title.toLowerCase().includes(term) && !c.code.toLowerCase().includes(term)) return false;
      }
      if (params.departmentId && params.departmentId !== 'all') {
        if (c.departmentId !== Number(params.departmentId)) return false;
      }
      if (params.instructorId && params.instructorId !== 'all') {
        if (c.instructorId !== Number(params.instructorId)) return false;
      }
      if (params.credits && params.credits !== 'all') {
        if (c.credits !== Number(params.credits)) return false;
      }
      return true;
    });

    if (params.sortBy) {
      filtered = filtered.sort((a, b) => {
        const isDesc = params.sortOrder === 'desc';
        if (params.sortBy === 'title') {
          return isDesc ? b.title.localeCompare(a.title) : a.title.localeCompare(b.title);
        } else if (params.sortBy === 'credits') {
          return isDesc ? b.credits - a.credits : a.credits - b.credits;
        } else if (params.sortBy === 'id') {
          return isDesc ? b.id - a.id : a.id - b.id;
        }
        return isDesc ? b.code.localeCompare(a.code) : a.code.localeCompare(b.code);
      });
    }

    const totalItems = filtered.length;
    const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
    const items = filtered.slice((page - 1) * pageSize, page * pageSize).map((c) => ({
      ...c,
      department: this.departments.find((d) => d.id === c.departmentId) || null,
      instructor: this.instructors.find((i) => i.id === c.instructorId) || null,
    }));

    return {
      items,
      pagination: { currentPage: page, pageSize, totalItems, totalPages },
    };
  }

  public async getCourses(): Promise<Course[]> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const query = `
          query GetCourses {
            courses {
              id
              title
              code
              credits
              departmentId
              department {
                id
                name
                code
              }
              instructorId
              instructor {
                id
                name
                email
              }
            }
          }
        `;
        const res = await this.executeGraphQl<{ courses: Course[] }>(query);
        if (res.data?.courses) return res.data.courses;
      } else {
        const res = await fetch(`${this.baseUrl}/courses`, {
          headers: this.getHeaders(),
        });
        if (res.ok) return await res.json();
      }
    }

    return this.courses.map((c) => ({
      ...c,
      department: this.departments.find((d) => d.id === c.departmentId) || null,
      instructor: this.instructors.find((i) => i.id === c.instructorId) || null,
      enrollments: this.enrollments.filter((e) => e.courseId === c.id),
    }));
  }

  public async createCourse(input: CreateCourseInput): Promise<Course> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const mutation = `
          mutation CreateCourse($input: CourseInput!) {
            createCourse(input: $input) {
              id
              title
              code
              credits
              departmentId
              instructorId
            }
          }
        `;
        const res = await this.executeGraphQl<{ createCourse: Course }>(mutation, {
          input: {
            title: input.title,
            code: input.code,
            credits: input.credits,
            departmentId: input.departmentId,
            instructorId: input.instructorId ?? null,
          },
        });
        if (res.data?.createCourse) {
          this.courses.push(res.data.createCourse);
          this.notify();
          return res.data.createCourse;
        }
      } else {
        const res = await fetch(`${this.baseUrl}/courses`, {
          method: 'POST',
          headers: this.getHeaders({ 'Content-Type': 'application/json' }),
          body: JSON.stringify(input),
        });
        if (res.ok) {
          const created = await res.json();
          this.courses.push(created);
          this.notify();
          return created;
        }
      }
    }

    const newId = Math.max(...this.courses.map((c) => c.id), 0) + 1;
    const newCourse: Course = {
      id: newId,
      ...input,
      department: this.departments.find((d) => d.id === input.departmentId) || null,
      instructor: this.instructors.find((i) => i.id === input.instructorId) || null,
    };
    this.courses.push(newCourse);
    this.logActivity('course_added', `Course ${input.code} - ${input.title} published`, `${input.credits} Credits assigned`, 'Curriculum');
    this.notify();
    return newCourse;
  }

  public async updateCourse(id: number, input: UpdateCourseInput): Promise<Course> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/courses/${id}`, {
        method: 'PUT',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(input),
      });
      if (res.ok) {
        const updated = await res.json();
        const idx = this.courses.findIndex((c) => c.id === id);
        if (idx !== -1) this.courses[idx] = updated;
        this.notify();
        return updated;
      }
    }
    const idx = this.courses.findIndex((c) => c.id === id);
    if (idx === -1) throw new Error('Course not found');
    this.courses[idx] = {
      ...this.courses[idx],
      ...input,
      department: input.departmentId ? this.departments.find((d) => d.id === input.departmentId) || null : this.courses[idx].department,
      instructor: input.instructorId ? this.instructors.find((i) => i.id === input.instructorId) || null : this.courses[idx].instructor,
    };
    this.notify();
    return this.courses[idx];
  }

  public async deleteCourse(id: number): Promise<boolean> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/courses/${id}`, {
        method: 'DELETE',
        headers: this.getHeaders(),
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}: Failed to delete course ${id}`);
      }
    }
    this.courses = this.courses.filter((c) => c.id !== id);
    this.enrollments = this.enrollments.filter((e) => e.courseId !== id);
    this.notify();
    return true;
  }

  // ==========================================
  // INSTRUCTORS
  // ==========================================

  public async getInstructors(): Promise<Instructor[]> {
    if (this.backendConnected && this.mode === 'graphql') {
      const query = `
        query GetInstructors {
          instructors {
            id
            name
            email
            departmentId
            department {
              id
              name
              code
            }
          }
        }
      `;
      const res = await this.executeGraphQl<{ instructors: Instructor[] }>(query);
      if (res.data?.instructors) return res.data.instructors;
    }
    return this.instructors.map((i) => ({
      ...i,
      department: this.departments.find((d) => d.id === i.departmentId) || null,
      courses: this.courses.filter((c) => c.instructorId === i.id),
    }));
  }

  // ==========================================
  // ENROLLMENTS
  // ==========================================

  public async getEnrollmentsPaginated(params: QueryOptions = {}): Promise<PaginatedResult<Enrollment>> {
    const page = Math.max(1, params.page || 1);
    const pageSize = Math.max(1, params.pageSize || 8);

    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const offset = (page - 1) * pageSize;
        const query = `
          query GetEnrollmentsPage($limit: Int, $offset: Int) {
            enrollments(limit: $limit, offset: $offset) {
              id
              studentId
              student {
                id
                name
                email
              }
              courseId
              course {
                id
                title
                code
                credits
              }
              grade
              gradePoints
              enrollmentDate
            }
            enrollmentsCount
            courses {
              id
              title
              code
            }
            students(limit: 50) {
              id
              name
            }
          }
        `;
        try {
          const res = await this.executeGraphQl<{
            enrollments: Enrollment[];
            enrollmentsCount?: number;
            courses?: Course[];
            students?: Student[];
          }>(query, { limit: pageSize, offset });
          if (res.data?.enrollments) {
            let items = res.data.enrollments.map((e) => ({
              ...e,
              student: e.student || this.students.find((s) => s.id === e.studentId) || null,
              course: e.course || this.courses.find((c) => c.id === e.courseId) || null,
            }));

            if (params.courseId && params.courseId !== 'all') {
              items = items.filter(e => e.courseId === Number(params.courseId));
            }
            if (params.grade && params.grade !== 'all') {
              items = items.filter(e => (e.grade ?? '').startsWith(params.grade!));
            }
            if (params.search) {
              const term = params.search.toLowerCase();
              items = items.filter(e => {
                const sMatch = e.student?.name.toLowerCase().includes(term) ?? false;
                const cMatch = (e.course?.title.toLowerCase().includes(term) || e.course?.code.toLowerCase().includes(term)) ?? false;
                return sMatch || cMatch;
              });
            }

            const totalItems = res.data.enrollmentsCount ?? items.length;
            const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
            return {
              items,
              pagination: {
                currentPage: page,
                pageSize,
                totalItems,
                totalPages,
              },
              courses: res.data.courses,
              students: res.data.students,
            };
          }
        } catch (err) {
          console.error('getEnrollmentsPaginated GraphQL error:', err);
        }
      } else {
        const qp = new URLSearchParams();
        qp.set('page', String(page));
        qp.set('pageSize', String(pageSize));
        if (params.courseId && params.courseId !== 'all') qp.set('courseId', String(params.courseId));
        if (params.grade && params.grade !== 'all') qp.set('grade', params.grade);
        if (params.sortBy) qp.set('sortBy', params.sortBy);
        if (params.sortOrder) qp.set('sortOrder', params.sortOrder);

        try {
          const res = await fetch(`${this.baseUrl}/enrollments?${qp.toString()}`, {
            headers: this.getHeaders(),
          });
          if (res.ok) {
            const data = await res.json();
            if (data.items && typeof data.totalItems === 'number') {
              return {
                items: data.items.map((e: Enrollment) => ({
                  ...e,
                  student: this.students.find((s) => s.id === e.studentId) || e.student || null,
                  course: this.courses.find((c) => c.id === e.courseId) || e.course || null,
                })),
                pagination: {
                  currentPage: data.currentPage,
                  pageSize: data.pageSize,
                  totalItems: data.totalItems,
                  totalPages: data.totalPages,
                },
              };
            }
          }
        } catch (err) {
          console.error('getEnrollmentsPaginated network error:', err);
        }
      }
    }

    let filtered = this.enrollments.filter(e => {
      if (params.courseId && params.courseId !== 'all') {
        if (e.courseId !== Number(params.courseId)) return false;
      }
      if (params.grade && params.grade !== 'all') {
        if (!(e.grade ?? '').startsWith(params.grade)) return false;
      }
      if (params.search) {
        const term = params.search.toLowerCase();
        const student = this.students.find(s => s.id === e.studentId);
        const course = this.courses.find(c => c.id === e.courseId);
        const sMatch = student?.name.toLowerCase().includes(term) ?? false;
        const cMatch = (course?.title.toLowerCase().includes(term) || course?.code.toLowerCase().includes(term)) ?? false;
        if (!sMatch && !cMatch) return false;
      }
      return true;
    });

    if (params.sortBy) {
      filtered = filtered.sort((a, b) => {
        const isDesc = params.sortOrder === 'desc';
        if (params.sortBy === 'grade') {
          return isDesc ? (b.grade ?? '').localeCompare(a.grade ?? '') : (a.grade ?? '').localeCompare(b.grade ?? '');
        } else if (params.sortBy === 'date') {
          return isDesc ? (b.enrollmentDate ?? '').localeCompare(a.enrollmentDate ?? '') : (a.enrollmentDate ?? '').localeCompare(b.enrollmentDate ?? '');
        }
        return isDesc ? b.id - a.id : a.id - b.id;
      });
    }

    const totalItems = filtered.length;
    const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
    const items = filtered.slice((page - 1) * pageSize, page * pageSize).map((e) => ({
      ...e,
      student: this.students.find((s) => s.id === e.studentId) || null,
      course: this.courses.find((c) => c.id === e.courseId) || null,
    }));

    return {
      items,
      pagination: { currentPage: page, pageSize, totalItems, totalPages },
    };
  }

  public async getEnrollments(): Promise<Enrollment[]> {
    if (this.backendConnected && this.mode === 'graphql') {
      const query = `
        query GetEnrollments {
          enrollments {
            id
            studentId
            student {
              id
              name
              email
            }
            courseId
            course {
              id
              title
              code
              credits
            }
            grade
            gradePoints
            enrollmentDate
          }
        }
      `;
      const res = await this.executeGraphQl<{ enrollments: Enrollment[] }>(query);
      if (res.data?.enrollments) return res.data.enrollments;
    }

    return this.enrollments.map((e) => ({
      ...e,
      student: this.students.find((s) => s.id === e.studentId) || null,
      course: this.courses.find((c) => c.id === e.courseId) || null,
    }));
  }

  public async createEnrollment(input: CreateEnrollmentInput): Promise<Enrollment> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/enrollments`, {
        method: 'POST',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(input),
      });
      if (res.ok) {
        const created = await res.json();
        this.enrollments.push(created);
        this.notify();
        return created;
      }
    }

    const newId = Math.max(...this.enrollments.map((e) => e.id), 0) + 1;
    const student = this.students.find((s) => s.id === input.studentId);
    const course = this.courses.find((c) => c.id === input.courseId);

    const newEnrollment: Enrollment = {
      id: newId,
      studentId: input.studentId,
      courseId: input.courseId,
      grade: input.grade || 'In Progress',
      gradePoints: input.gradePoints ?? (input.grade === 'A' ? 4.0 : input.grade === 'B' ? 3.0 : 0.0),
      enrollmentDate: input.enrollmentDate || new Date().toISOString().split('T')[0],
      student,
      course,
    };
    this.enrollments.push(newEnrollment);
    this.logActivity(
      'enrollment',
      `${student?.name || 'Student'} enrolled in ${course?.code || 'Course'}`,
      `Semester registration confirmed`,
      'Enrollment'
    );
    this.notify();
    return newEnrollment;
  }

  public async updateEnrollment(id: number, input: UpdateEnrollmentInput): Promise<Enrollment> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/enrollments/${id}`, {
        method: 'PUT',
        headers: this.getHeaders({ 'Content-Type': 'application/json' }),
        body: JSON.stringify(input),
      });
      if (res.ok) {
        const updated = await res.json();
        const idx = this.enrollments.findIndex((e) => e.id === id);
        if (idx !== -1) this.enrollments[idx] = updated;
        this.notify();
        return updated;
      }
    }

    const idx = this.enrollments.findIndex((e) => e.id === id);
    if (idx === -1) throw new Error('Enrollment not found');
    this.enrollments[idx] = { ...this.enrollments[idx], ...input };
    if (input.grade) {
      const e = this.enrollments[idx];
      const s = this.students.find((st) => st.id === e.studentId);
      const c = this.courses.find((cr) => cr.id === e.courseId);
      this.logActivity('grade', `Grade recorded for ${s?.name || 'Student'}`, `${c?.code || 'Course'}: Grade ${input.grade}`, 'Gradebook');
    }
    this.notify();
    return this.enrollments[idx];
  }

  public async deleteEnrollment(id: number): Promise<boolean> {
    if (this.backendConnected) {
      const res = await fetch(`${this.baseUrl}/enrollments/${id}`, {
        method: 'DELETE',
        headers: this.getHeaders(),
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}: Failed to delete enrollment ${id}`);
      }
    }
    this.enrollments = this.enrollments.filter((e) => e.id !== id);
    this.notify();
    return true;
  }

  // ==========================================
  // GRAPHORM VIEW MODELS
  // ==========================================

  /**
   * Stage 1: Database-backed physical view (DepartmentStats)
   */
  public async getDepartmentStats(): Promise<DepartmentStats[]> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const query = `
          query GetDepartmentStats {
            departmentStats {
              id
              departmentName
              studentCount
              courseCount
            }
          }
        `;
        const res = await this.executeGraphQl<{ departmentStats: DepartmentStats[] }>(query);
        if (res.data?.departmentStats) return res.data.departmentStats;
      } else {
        const res = await fetch(`${this.baseUrl}/stats`, {
          headers: this.getHeaders(),
        });
        if (res.ok) return await res.json();
      }
    }

    return this.departments.map((d) => {
      const studentCount = this.students.filter((s) => s.departmentId === d.id).length;
      const courseCount = this.courses.filter((c) => c.departmentId === d.id).length;
      return {
        id: d.id,
        departmentName: d.name,
        studentCount,
        courseCount,
      };
    });
  }

  /**
   * Stage 2: GraphORM Virtual Aggregated View (StudentDashboard)
   */
  public async getStudentDashboardsPaginated(params: QueryOptions = {}): Promise<PaginatedResult<StudentDashboard>> {
    const page = Math.max(1, params.page || 1);
    const pageSize = Math.max(1, params.pageSize || 5);

    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const offset = (page - 1) * pageSize;
        const query = `
          query GetAnalyticsPage($limit: Int, $offset: Int) {
            studentDashboards(limit: $limit, offset: $offset) {
              studentId
              studentName
              departmentName
              enrolledCourses
              avgGradePoints
            }
            studentDashboardsCount
            departmentStats {
              id
              departmentName
              studentCount
              courseCount
            }
          }
        `;
        try {
          const res = await this.executeGraphQl<{
            studentDashboards: StudentDashboard[];
            studentDashboardsCount?: number;
            departmentStats?: DepartmentStats[];
          }>(query, { limit: pageSize, offset });
          if (res.data?.studentDashboards) {
            let items = res.data.studentDashboards;

            if (params.search) {
              const term = params.search.toLowerCase();
              items = items.filter(s =>
                s.studentName.toLowerCase().includes(term) ||
                (s.departmentName?.toLowerCase().includes(term) ?? false)
              );
            }
            if (params.minCourses != null && params.minCourses > 0) {
              items = items.filter(s => s.enrolledCourses >= params.minCourses!);
            }

            const totalItems = res.data.studentDashboardsCount ?? items.length;
            const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
            return {
              items,
              pagination: {
                currentPage: page,
                pageSize,
                totalItems,
                totalPages,
              },
              departmentStats: res.data.departmentStats,
            };
          }
        } catch (err) {
          console.error('getStudentDashboardsPaginated GraphQL error:', err);
        }
      } else {
        const qp = new URLSearchParams();
        qp.set('page', String(page));
        qp.set('pageSize', String(pageSize));
        if (params.search) qp.set('search', params.search);
        if (params.minCourses != null && params.minCourses > 0) qp.set('minCourses', String(params.minCourses));
        if (params.sortBy) qp.set('sortBy', params.sortBy);
        if (params.sortOrder) qp.set('sortOrder', params.sortOrder);

        try {
          const res = await fetch(`${this.baseUrl}/dashboards?${qp.toString()}`, {
            headers: this.getHeaders(),
          });
          if (res.ok) {
            const data = await res.json();
            if (data.items && typeof data.totalItems === 'number') {
              return {
                items: data.items,
                pagination: {
                  currentPage: data.currentPage,
                  pageSize: data.pageSize,
                  totalItems: data.totalItems,
                  totalPages: data.totalPages,
                },
              };
            }
          }
        } catch (err) {
          console.error('getStudentDashboardsPaginated network error:', err);
        }
      }
    }

    const all = await this.getStudentDashboards();
    let filtered = all.filter(s => {
      if (params.search) {
        const term = params.search.toLowerCase();
        if (!s.studentName.toLowerCase().includes(term) && !(s.departmentName?.toLowerCase().includes(term) ?? false)) {
          return false;
        }
      }
      if (params.minCourses != null && params.minCourses > 0) {
        if (s.enrolledCourses < params.minCourses) return false;
      }
      return true;
    });

    if (params.sortBy) {
      filtered = filtered.sort((a, b) => {
        const isDesc = params.sortOrder === 'desc';
        if (params.sortBy === 'studentName') {
          return isDesc ? b.studentName.localeCompare(a.studentName) : a.studentName.localeCompare(b.studentName);
        } else if (params.sortBy === 'departmentName') {
          return isDesc ? (b.departmentName || '').localeCompare(a.departmentName || '') : (a.departmentName || '').localeCompare(b.departmentName || '');
        } else if (params.sortBy === 'enrolledCourses') {
          return isDesc ? b.enrolledCourses - a.enrolledCourses : a.enrolledCourses - b.enrolledCourses;
        }
        const gpaA = a.avgGradePoints ?? 0;
        const gpaB = b.avgGradePoints ?? 0;
        return isDesc ? gpaB - gpaA : gpaA - gpaB;
      });
    }

    const totalItems = filtered.length;
    const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
    const items = filtered.slice((page - 1) * pageSize, page * pageSize);

    return {
      items,
      pagination: { currentPage: page, pageSize, totalItems, totalPages },
    };
  }

  public async getStudentDashboards(): Promise<StudentDashboard[]> {
    if (this.backendConnected) {
      if (this.mode === 'graphql') {
        const query = `
          query GetStudentDashboards {
            studentDashboards {
              studentId
              studentName
              departmentName
              enrolledCourses
              avgGradePoints
            }
          }
        `;
        const res = await this.executeGraphQl<{ studentDashboards: StudentDashboard[] }>(query);
        if (res.data?.studentDashboards) return res.data.studentDashboards;
      } else {
        const res = await fetch(`${this.baseUrl}/dashboards`, {
          headers: this.getHeaders(),
        });
        if (res.ok) return await res.json();
      }
    }

    return this.students.map((s) => {
      const dept = this.departments.find((d) => d.id === s.departmentId);
      const studentEnrolls = this.enrollments.filter((e) => e.studentId === s.id);
      const enrolledCourses = studentEnrolls.length;
      const points = studentEnrolls.filter((e) => e.gradePoints != null).map((e) => e.gradePoints as number);
      const avgGradePoints = points.length > 0
        ? Number((points.reduce((a, b) => a + b, 0) / points.length).toFixed(2))
        : null;

      return {
        studentId: s.id,
        studentName: s.name,
        departmentName: dept ? dept.name : null,
        enrolledCourses,
        avgGradePoints,
      };
    });
  }

  public async getActivities(): Promise<ActivityItem[]> {
    return [...this.activities];
  }

  private logActivity(type: ActivityItem['type'], title: string, description: string, badge: string): void {
    const act: ActivityItem = {
      id: `act-${Date.now()}`,
      timestamp: 'Just now',
      type,
      title,
      description,
      badge,
    };
    this.activities.unshift(act);
    if (this.activities.length > 20) this.activities.pop();
  }

  // ==========================================
  // GRAPHQL DIRECT PLAYGROUND EXECUTION
  // ==========================================

  public async getDashboardOverview(): Promise<{
    departments: Department[];
    instructors: Instructor[];
    students: Student[];
    courses: Course[];
    enrollments: Enrollment[];
    departmentStats: DepartmentStats[];
    activities: ActivityItem[];
  }> {
    if (this.backendConnected && this.mode === 'graphql') {
      const query = `
        query GetDashboardOverview {
          departments { id name code }
          instructors { id name email departmentId }
          students { id name email gpa departmentId }
          courses { id title code credits departmentId instructorId }
          enrollments { id studentId courseId grade gradePoints enrollmentDate }
          departmentStats { id departmentName studentCount courseCount }
        }
      `;
      try {
        const res = await this.executeGraphQl<{
          departments: Department[];
          instructors: Instructor[];
          students: Student[];
          courses: Course[];
          enrollments: Enrollment[];
          departmentStats: DepartmentStats[];
        }>(query);

        if (res.data) {
          return {
            departments: res.data.departments || [],
            instructors: res.data.instructors || [],
            students: res.data.students || [],
            courses: res.data.courses || [],
            enrollments: res.data.enrollments || [],
            departmentStats: res.data.departmentStats || [],
            activities: [...this.activities],
          };
        }
      } catch (err) {
        console.error('getDashboardOverview GraphQL error:', err);
      }
    }

    const [depts, insts, studs, crss, enrs, deptSts, acts] = await Promise.all([
      this.getDepartments(),
      this.getInstructors(),
      this.getStudents(),
      this.getCourses(),
      this.getEnrollments(),
      this.getDepartmentStats(),
      this.getActivities(),
    ]);
    return {
      departments: depts,
      instructors: insts,
      students: studs,
      courses: crss,
      enrollments: enrs,
      departmentStats: deptSts,
      activities: acts,
    };
  }

  public async executeGraphQl<T = any>(
    query: string,
    variables?: Record<string, any>
  ): Promise<{ data?: T; errors?: Array<{ message: string; extensions?: any }>; durationMs: number }> {
    const start = performance.now();
    if (this.backendConnected) {
      const res = await fetch(this.graphqlUrl, {
        method: 'POST',
        headers: this.getHeaders({
          'Content-Type': 'application/json',
        }),
        body: JSON.stringify({ query, variables }),
      });
      if (!res.ok) {
        throw new Error(`GraphQL HTTP ${res.status}: ${res.statusText || 'Request failed'}`);
      }
      const json = await res.json();
      const durationMs = Math.round(performance.now() - start);
      return { ...json, durationMs };
    }

    const durationMs = Math.round(performance.now() - start);
    return this.simulateClientGraphQl(query, durationMs);
  }

  private simulateClientGraphQl(query: string, durationMs: number): { data?: any; errors?: any[]; durationMs: number } {
    const clean = query.replace(/\s+/g, ' ');
    const data: Record<string, any> = {};
    const errors: Array<{ message: string; locations?: Array<{ line: number; column: number }>; path?: Array<string | number>; extensions?: any }> = [];

    if (clean.includes('TriggerDepthLimitViolation') || clean.includes('MaxQueryDepthInstrumentation')) {
      return {
        errors: [
          {
            message: 'Query depth limit of 10 exceeded. Calculated depth: 11',
            locations: [{ line: 2, column: 3 }],
            extensions: {
              classification: 'ExecutionAborted',
              exception: 'com.graphorm.graphql.security.GraphOrmDepthExceededException',
              maxDepth: 10,
              actualDepth: 11,
            },
          },
        ],
        data: null,
        durationMs,
      };
    }

    if (clean.includes('TriggerComplexityLimitViolation') || clean.includes('MaxQueryComplexityInstrumentation')) {
      return {
        errors: [
          {
            message: 'Query complexity limit of 150 exceeded. Calculated complexity: 250',
            locations: [{ line: 2, column: 3 }],
            extensions: {
              classification: 'ExecutionAborted',
              exception: 'com.graphorm.graphql.security.GraphOrmComplexityExceededException',
              maxComplexity: 150,
              actualComplexity: 250,
            },
          },
        ],
        data: null,
        durationMs,
      };
    }

    if (clean.includes('salary') && this.currentRole !== 'ADMIN') {
      errors.push({
        message: `Access denied for field "salary": requires role ADMIN (current role: ${this.currentRole})`,
        locations: [{ line: 4, column: 5 }],
        path: ['instructors', 'salary'],
        extensions: {
          classification: 'Forbidden',
          code: 'FORBIDDEN',
          requiredRole: 'ADMIN',
          currentRole: this.currentRole,
        },
      });
    }

    if (clean.includes('createStudent')) {
      data.createStudent = {
        id: 9,
        name: 'John McCarthy',
        email: 'mccarthy@stanford.edu',
      };
    }

    if (clean.includes('instructors')) {
      data.instructors = this.instructors.map((i) => ({
        id: i.id,
        name: i.name,
        email: i.email,
        salary: this.currentRole === 'ADMIN' ? i.salary : undefined,
      }));
    }

    if (clean.includes('studentsConnection')) {
      data.studentsConnection = {
        edges: this.students.slice(0, 5).map((s, idx) => ({
          cursor: `cursor:${idx}`,
          node: s,
        })),
        pageInfo: {
          hasNextPage: this.students.length > 5,
          hasPreviousPage: false,
          startCursor: 'cursor:0',
          endCursor: 'cursor:4',
        },
        totalCount: this.students.length,
      };
    }

    if (clean.includes('students')) {
      data.students = this.students.map((s) => ({
        ...s,
        department: this.departments.find((d) => d.id === s.departmentId) || null,
        enrollments: this.enrollments.filter((e) => e.studentId === s.id).map((e) => ({
          ...e,
          course: this.courses.find((c) => c.id === e.courseId) || null,
        })),
      }));
    }

    if (clean.includes('departments')) {
      data.departments = this.departments.map((d) => ({
        ...d,
        courses: this.courses.filter((c) => c.departmentId === d.id),
      }));
    }

    if (clean.includes('courses')) {
      data.courses = this.courses.map((c) => ({
        ...c,
        department: this.departments.find((d) => d.id === c.departmentId) || null,
        instructor: this.instructors.find((i) => i.id === c.instructorId) || null,
      }));
    }

    if (clean.includes('departmentStats')) {
      data.departmentStats = this.departments.map((d) => ({
        id: d.id,
        departmentName: d.name,
        studentCount: this.students.filter((s) => s.departmentId === d.id).length,
        courseCount: this.courses.filter((c) => c.departmentId === d.id).length,
      }));
    }

    if (clean.includes('studentDashboards')) {
      data.studentDashboards = this.students.map((s) => {
        const dept = this.departments.find((d) => d.id === s.departmentId);
        const enrolls = this.enrollments.filter((e) => e.studentId === s.id);
        const pts = enrolls.filter((e) => e.gradePoints != null).map((e) => e.gradePoints as number);
        return {
          studentId: s.id,
          studentName: s.name,
          departmentName: dept?.name || null,
          enrolledCourses: enrolls.length,
          avgGradePoints: pts.length ? Number((pts.reduce((a, b) => a + b, 0) / pts.length).toFixed(2)) : null,
        };
      });
    }

    if (clean.includes('studentsCount')) {
      data.studentsCount = this.students.length;
    }
    if (clean.includes('departmentsCount')) {
      data.departmentsCount = this.departments.length;
    }
    if (clean.includes('coursesCount')) {
      data.coursesCount = this.courses.length;
    }
    if (clean.includes('enrollmentsCount')) {
      data.enrollmentsCount = this.enrollments.length;
    }
    if (clean.includes('studentDashboardsCount')) {
      data.studentDashboardsCount = this.students.length;
    }

    return { data, errors: errors.length > 0 ? errors : undefined, durationMs };
  }

  public async executeDepthLimitTest(): Promise<{
    response: { data?: any; errors?: any[]; durationMs: number };
    depth: { max: number; actual: number };
  }> {
    const query = `query TriggerDepthLimitViolation {
  students {
    id
    name
    department {
      students {
        enrollments {
          course {
            department {
              students {
                name
              }
            }
          }
        }
      }
    }
  }
}`;
    const response = await this.executeGraphQl(query);
    return {
      response,
      depth: { max: 10, actual: 11 },
    };
  }

  public async executeComplexityLimitTest(): Promise<{
    response: { data?: any; errors?: any[]; durationMs: number };
    complexity: { max: number; actual: number };
  }> {
    const query = `query TriggerComplexityLimitViolation {
  students(first: 50) {
    id
    name
    enrollments(first: 50) {
      course {
        title
        department {
          name
        }
      }
    }
  }
}`;
    const response = await this.executeGraphQl(query);
    return {
      response,
      complexity: { max: 150, actual: 250 },
    };
  }

  // ==========================================
  // MULTI-DIALECT, MIGRATIONS & ADVANCED ENGINE
  // ==========================================

  public getDialectComparisons(): DialectComparison[] {
    return [
      {
        dialect: 'POSTGRESQL',
        displayName: 'PostgreSQL 16+',
        driver: 'org.postgresql.Driver',
        quoteChar: '"',
        selectSql: 'SELECT "id", "name", "email" FROM "students" WHERE "gpa" >= ? ORDER BY "name" ASC LIMIT ? OFFSET ?;',
        upsertSql: `INSERT INTO "students" ("name", "email", "gpa", "department_id", "version")
VALUES (?, ?, ?, ?, 1)
ON CONFLICT ("email") DO UPDATE SET
  "name" = EXCLUDED."name",
  "gpa" = EXCLUDED."gpa",
  "version" = "students"."version" + 1
RETURNING "id", "version";`,
        paginationSql: 'LIMIT ? OFFSET ?',
        lastInsertIdSql: 'RETURNING "id"',
      },
      {
        dialect: 'MYSQL',
        displayName: 'MySQL 8.0+',
        driver: 'com.mysql.cj.jdbc.Driver',
        quoteChar: '`',
        selectSql: 'SELECT `id`, `name`, `email` FROM `students` WHERE `gpa` >= ? ORDER BY `name` ASC LIMIT ? OFFSET ?;',
        upsertSql: `INSERT INTO \`students\` (\`name\`, \`email\`, \`gpa\`, \`department_id\`, \`version\`)
VALUES (?, ?, ?, ?, 1)
ON DUPLICATE KEY UPDATE
  \`name\` = VALUES(\`name\`),
  \`gpa\` = VALUES(\`gpa\`),
  \`version\` = \`students\`.\`version\` + 1;`,
        paginationSql: 'LIMIT ? OFFSET ?',
        lastInsertIdSql: 'SELECT LAST_INSERT_ID();',
      },
      {
        dialect: 'SQLITE',
        displayName: 'SQLite 3.45+',
        driver: 'org.sqlite.JDBC',
        quoteChar: '"',
        selectSql: 'SELECT "id", "name", "email" FROM "students" WHERE "gpa" >= ? ORDER BY "name" ASC LIMIT ? OFFSET ?;',
        upsertSql: `INSERT INTO "students" ("name", "email", "gpa", "department_id", "version")
VALUES (?, ?, ?, ?, 1)
ON CONFLICT ("email") DO UPDATE SET
  "name" = excluded."name",
  "gpa" = excluded."gpa",
  "version" = "students"."version" + 1
RETURNING "id", "version";`,
        paginationSql: 'LIMIT ? OFFSET ?',
        lastInsertIdSql: 'last_insert_rowid() / RETURNING "id"',
      },
    ];
  }

  public getDialectErrorMappings(dialect: SupportedDialect): DialectErrorMapping[] {
    switch (dialect) {
      case 'POSTGRESQL':
        return [
          {
            rawErrorCode: '23505',
            rawSqlState: '23505',
            databaseMessage: 'ERROR: duplicate key value violates unique constraint "students_email_key"',
            graphormException: 'com.graphorm.core.exception.DuplicateKeyException',
            portableCategory: 'DUPLICATE_KEY',
            description: 'Unique constraint conflict mapped from PostgreSQL SQLSTATE 23505',
          },
          {
            rawErrorCode: '23503',
            rawSqlState: '23503',
            databaseMessage: 'ERROR: insert or update on table "students" violates foreign key constraint "fk_students_dept"',
            graphormException: 'com.graphorm.core.exception.ForeignKeyViolationException',
            portableCategory: 'FOREIGN_KEY',
            description: 'Foreign key lookup failure mapped from PostgreSQL SQLSTATE 23503',
          },
          {
            rawErrorCode: '23514',
            rawSqlState: '23514',
            databaseMessage: 'ERROR: new row for relation "students" violates check constraint "chk_gpa_range"',
            graphormException: 'com.graphorm.core.exception.CheckConstraintViolationException',
            portableCategory: 'CHECK_CONSTRAINT',
            description: 'Check expression constraint mapped from PostgreSQL SQLSTATE 23514',
          },
        ];
      case 'MYSQL':
        return [
          {
            rawErrorCode: 1062,
            rawSqlState: '23000',
            databaseMessage: "Error 1062 (23000): Duplicate entry 'hopper@student.edu' for key 'students.email'",
            graphormException: 'com.graphorm.core.exception.DuplicateKeyException',
            portableCategory: 'DUPLICATE_KEY',
            description: 'Unique key error mapped from MySQL error code 1062',
          },
          {
            rawErrorCode: 1452,
            rawSqlState: '23000',
            databaseMessage: 'Error 1452 (23000): Cannot add or update a child row: a foreign key constraint fails',
            graphormException: 'com.graphorm.core.exception.ForeignKeyViolationException',
            portableCategory: 'FOREIGN_KEY',
            description: 'Foreign key error mapped from MySQL error code 1452',
          },
          {
            rawErrorCode: 3819,
            rawSqlState: 'HY000',
            databaseMessage: "Error 3819 (HY000): Check constraint 'chk_gpa_range' is violated",
            graphormException: 'com.graphorm.core.exception.CheckConstraintViolationException',
            portableCategory: 'CHECK_CONSTRAINT',
            description: 'Check constraint error mapped from MySQL error code 3819',
          },
        ];
      case 'SQLITE':
        return [
          {
            rawErrorCode: 19,
            rawSqlState: 'SQLITE_CONSTRAINT_UNIQUE',
            databaseMessage: '[SQLITE_CONSTRAINT_UNIQUE] A UNIQUE constraint failed (UNIQUE constraint failed: students.email)',
            graphormException: 'com.graphorm.core.exception.DuplicateKeyException',
            portableCategory: 'DUPLICATE_KEY',
            description: 'Unique constraint error mapped from SQLite extended error code 2067',
          },
          {
            rawErrorCode: 19,
            rawSqlState: 'SQLITE_CONSTRAINT_FOREIGNKEY',
            databaseMessage: '[SQLITE_CONSTRAINT_FOREIGNKEY] A FOREIGN KEY constraint failed',
            graphormException: 'com.graphorm.core.exception.ForeignKeyViolationException',
            portableCategory: 'FOREIGN_KEY',
            description: 'Foreign key violation mapped from SQLite extended error code 787',
          },
          {
            rawErrorCode: 19,
            rawSqlState: 'SQLITE_CONSTRAINT_CHECK',
            databaseMessage: '[SQLITE_CONSTRAINT_CHECK] A CHECK constraint failed (CHECK constraint failed: gpa >= 0.0 AND gpa <= 4.0)',
            graphormException: 'com.graphorm.core.exception.CheckConstraintViolationException',
            portableCategory: 'CHECK_CONSTRAINT',
            description: 'Check constraint mapped from SQLite extended error code 275',
          },
        ];
    }
  }

  public getMigrationPlan(): MigrationPlan {
    return {
      version: '20261122_120000_add_scholarships_and_refactor_admissions',
      checksum: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855',
      advisoryLock: "SELECT pg_advisory_lock(hashtext('graphorm_migrations'));",
      hasDestructiveChanges: true,
      operations: [
        {
          id: 'op-1',
          order: 1,
          type: 'CREATE_TABLE',
          entity: 'Scholarship',
          sql: `CREATE TABLE IF NOT EXISTS "scholarships" (
  "id" BIGSERIAL PRIMARY KEY,
  "name" VARCHAR(255) NOT NULL,
  "amount" NUMERIC(10, 2) NOT NULL,
  "department_id" BIGINT REFERENCES "departments"("id") ON DELETE CASCADE,
  "created_at" TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);`,
          isDestructive: false,
        },
        {
          id: 'op-2',
          order: 2,
          type: 'CREATE_INDEX',
          entity: 'Scholarship',
          sql: 'CREATE INDEX IF NOT EXISTS "idx_scholarships_dept" ON "scholarships" ("department_id");',
          isDestructive: false,
        },
        {
          id: 'op-3',
          order: 3,
          type: 'ADD_COLUMN',
          entity: 'Student',
          sql: 'ALTER TABLE "students" ADD COLUMN IF NOT EXISTS "honor_roll" BOOLEAN NOT NULL DEFAULT FALSE;',
          isDestructive: false,
        },
        {
          id: 'op-4',
          order: 4,
          type: 'DROP_COLUMN',
          entity: 'Student',
          sql: 'ALTER TABLE "students" DROP COLUMN IF EXISTS "legacy_rank";',
          isDestructive: true,
          destructiveWarning: 'Destructive change detected: Column "legacy_rank" on table "students" will be dropped. Historical values cannot be recovered without a rollback snapshot.',
        },
      ],
    };
  }

  public simulateParameterChunking(totalParams: number, maxChunkSize: number = 1000): ChunkingSimulation {
    const chunkCount = Math.ceil(totalParams / maxChunkSize);
    const chunks: Array<{ chunkIndex: number; parameterCount: number; sqlFragment: string }> = [];

    for (let i = 0; i < chunkCount; i++) {
      const remaining = totalParams - i * maxChunkSize;
      const count = Math.min(remaining, maxChunkSize);
      chunks.push({
        chunkIndex: i + 1,
        parameterCount: count,
        sqlFragment: `"id" IN (${count > 3 ? '?, ?, ...' : '?, ?'}) [${count} params]`,
      });
    }

    const whereClauses = chunks.map((c) => `"id" IN (${c.parameterCount} positional markers)`).join(' OR ');
    const compiledWhereSql = `SELECT * FROM "students" WHERE (${whereClauses});`;

    return {
      totalParameters: totalParams,
      maxChunkSize,
      chunkCount,
      chunks,
      compiledWhereSql,
    };
  }

  public simulateInjectedMutation(clientInput: Record<string, unknown>): InjectedFieldSimulation[] {
    const securityContext: Record<string, unknown> = {
      tenantId: 'tenant-engineering-prod',
      userId: 'usr_dean_alan_turing',
    };

    const definitions: Array<{ fieldName: string; injectedFrom: string }> = [
      { fieldName: 'tenantId', injectedFrom: 'jwt.claim("tenant_id")' },
      { fieldName: 'createdById', injectedFrom: 'securityContext.getAuthentication().getName()' },
    ];

    return definitions.map((def) => {
      const supplied = clientInput[def.fieldName];
      const trusted = def.fieldName === 'tenantId' ? securityContext.tenantId : securityContext.userId;
      const isTampered = supplied !== undefined && supplied !== trusted;

      return {
        fieldName: def.fieldName,
        injectedFrom: def.injectedFrom,
        clientSuppliedValue: supplied ?? '(omitted by client)',
        sanitizedInputValue: '(stripped from GraphQL input DTO)',
        securityContextValue: trusted,
        persistedValue: trusted,
        isTampered: Boolean(isTampered),
      };
    });
  }

  // ==========================================
  // DEVEX: LINTER, FORMATTER, CODEGEN & EXPLAIN
  // ==========================================

  public getSchemaLintDiagnostics(): LintDiagnostic[] {
    return [
      {
        ruleId: 'LINT-001',
        severity: 'WARNING',
        message: 'Relation field "department" on model "Student" references "departmentId", which lacks an explicit @@index. Lookups will trigger sequential scans.',
        line: 85,
        column: 3,
        fixSuggestion: 'Add @@index([departmentId]) to model Student',
      },
      {
        ruleId: 'LINT-002',
        severity: 'INFO',
        message: 'Model "Student" uses optimistic locking via @version. Consider adding @cached to reduce primary key read load.',
        line: 80,
        column: 1,
        fixSuggestion: 'Add @cached(ttl: "15m", tags: ["students"])',
      },
      {
        ruleId: 'LINT-003',
        severity: 'WARNING',
        message: 'View "StudentDashboard" aggregates "e.id" without an explicit filter on enrollment status. Unenrolled students will yield count 0.',
        line: 289,
        column: 3,
        fixSuggestion: 'Specify filtering condition in @@leftJoin or query filter',
      },
    ];
  }

  public getFormattedSchema(): string {
    return `datasource db {
  provider = "postgresql"
  url      = "postgresql://localhost:5432/university_db"
}

generator client {
  provider = "graphorm-client-java"
  output   = "./generated"
}

model Department {
  id          Int          @id @default(autoincrement())
  name        String       @map("dept_name")
  code        String       @unique
  students    Student[]
  courses     Course[]
  instructors Instructor[]

  @@map("departments")
}

model Student {
  id           Int          @id @default(autoincrement())
  name         String
  email        String       @unique
  gpa          Float?       @auth(roles: ["ADMIN", "INSTRUCTOR"])
  version      Int          @default(1) @version
  departmentId Int?         @map("department_id")
  department   Department?  @relation(fields: [departmentId], references: [id])
  enrollments  Enrollment[]

  @@index([departmentId])
  @@map("students")
}

// Stage 3 Raw SQL Subquery View with Window Function
view DepartmentGpaRank {
  studentId      Int     @map("student_id")
  studentName    String  @map("student_name")
  departmentName String  @map("department_name")
  gpa            Float   @map("gpa")
  departmentRank Int     @map("dept_rank")

  @@query("""
    WITH RankedStudents AS (
      SELECT s.id AS student_id,
             s.name AS student_name,
             d.dept_name AS department_name,
             s.gpa,
             DENSE_RANK() OVER (PARTITION BY s.department_id ORDER BY s.gpa DESC) AS dept_rank
      FROM students s
      JOIN departments d ON s.department_id = d.id
    )
    SELECT * FROM RankedStudents;
  """)
}`;
  }

  public getGeneratedJavaCode(modelName: string = 'Student'): {
    recordJava: string;
    clientJava: string;
  } {
    return {
      recordJava: `package com.graphorm.generated.model;

import com.graphorm.core.annotation.*;
import java.util.Optional;
import java.util.List;

/**
 * Immutable Java 21 Record generated by JavaPoet (graphorm-generator).
 * Single source of truth compiled directly from schema.graphorm.
 */
@EntityRecord(table = "students")
public record StudentRecord(
    @Id Long id,
    String name,
    String email,
    Optional<Double> gpa,
    @Version Integer version,
    Optional<Long> departmentId
) {
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private Long id;
        private String name;
        private String email;
        private Optional<Double> gpa = Optional.empty();
        private Integer version = 1;
        private Optional<Long> departmentId = Optional.empty();

        public Builder id(Long id) { this.id = id; return this; }
        public Builder name(String name) { this.name = name; return this; }
        public Builder email(String email) { this.email = email; return this; }
        public Builder gpa(Double gpa) { this.gpa = Optional.ofNullable(gpa); return this; }
        public Builder version(Integer version) { this.version = version; return this; }
        public Builder departmentId(Long deptId) { this.departmentId = Optional.ofNullable(deptId); return this; }

        public StudentRecord build() {
            return new StudentRecord(id, name, email, gpa, version, departmentId);
        }
    }
}`,
      clientJava: `package com.graphorm.generated.client;

import com.graphorm.jdbc.client.GraphOrmClient;
import com.graphorm.generated.model.StudentRecord;
import java.util.List;
import java.util.Optional;

/**
 * Fluent, type-safe database client generated by GraphORM.
 * Eliminates custom DAOs, RowMappers, and boilerplate SQL string concatenation.
 */
public class UniversityClient {
    private final GraphOrmClient client;

    public UniversityClient(GraphOrmClient client) {
        this.client = client;
    }

    public Optional<StudentRecord> findStudentById(Long id) {
        return client.student()
                     .where(s -> s.id().eq(id))
                     .findUnique();
    }

    public List<StudentRecord> findHonorsStudents(Double minGpa) {
        return client.student()
                     .where(s -> s.gpa().gte(minGpa))
                     .orderBy(s -> s.gpa().desc())
                     .findMany();
    }
}`,
    };
  }

  public getExplainPlan(queryName: string = 'NestedStudentsQuery'): ExplainPlanResult {
    return {
      nodeType: 'Index Scan using idx_students_dept on students',
      relationName: 'students',
      indexName: 'idx_students_dept',
      startupCost: 0.15,
      totalCost: 8.17,
      actualTotalTimeMs: 0.14,
      actualRows: 8,
      sharedHitBlocks: 4,
      planningTimeMs: 0.08,
      executionTimeMs: 0.18,
      queryFingerprint: 'SHA256: 7f8a9b2c3d4e5f60718293a4b5c6d7e8f9a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4',
      normalizedSql: 'SELECT "id", "name", "email" FROM "students" WHERE "department_id" = ? ORDER BY "name" ASC;',
      planJson: JSON.stringify(
        [
          {
            Plan: {
              'Node Type': 'Index Scan',
              'Relation Name': 'students',
              Alias: 's',
              'Index Name': 'idx_students_dept',
              'Startup Cost': 0.15,
              'Total Cost': 8.17,
              'Plan Rows': 8,
              'Plan Width': 68,
              'Actual Startup Time': 0.02,
              'Actual Total Time': 0.14,
              'Actual Rows': 8,
              'Actual Loops': 1,
              'Index Cond': '("department_id" = $1)',
              'Shared Hit Blocks': 4,
              'Shared Read Blocks': 0,
            },
            Planning: {
              'Shared Hit Blocks': 2,
              'Shared Read Blocks': 0,
            },
            'Planning Time': 0.08,
            'Execution Time': 0.18,
          },
        ],
        null,
        2
      ),
    };
  }

  public simulateStreamingExecution(
    totalRows: number = 100000,
    batchFetchSize: number = 500
  ): StreamingSimulation {
    const totalBatches = Math.ceil(totalRows / batchFetchSize);
    const batches: Array<{
      batchIndex: number;
      rowsInBatch: number;
      bufferedMemoryMb: number;
      streamingMemoryMb: number;
    }> = [];

    const previewBatches = Math.min(totalBatches, 5);
    for (let i = 1; i <= previewBatches; i++) {
      batches.push({
        batchIndex: i,
        rowsInBatch: batchFetchSize,
        bufferedMemoryMb: Math.round((i / totalBatches) * 512),
        streamingMemoryMb: 12,
      });
    }

    return {
      totalRows,
      batchFetchSize,
      totalBatches,
      standardMemoryPeakMb: 512,
      streamingMemoryConstantMb: 12,
      throughputRowsPerSec: 42000,
      durationMs: 2380,
      batches,
    };
  }
}

export { UniversityDataService };
export const api = new UniversityDataService();
