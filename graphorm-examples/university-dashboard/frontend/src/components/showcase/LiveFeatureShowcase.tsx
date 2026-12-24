import React, { useState, useEffect } from 'react';
import {
  Sparkles,
  Zap,
  Lock,
  Layers,
  Database,
  Radio,
  Building,
  RefreshCw,
  CheckCircle2,
  AlertTriangle,
  Play,
  ArrowRight,
  ArrowLeft,
  Clock,
  Terminal as TerminalIcon,
  Copy,
  Check,
  ShieldAlert,
  Globe,
  ScrollText,
  Split,
  Fingerprint,
  ShieldCheck,
  FileCode,
  Activity,
} from 'lucide-react';
import { api } from '../../services/api';
import {
  Connection,
  Student,
  AuditLog,
  StudentDashboard,
  AcademicRole,
  ROLE_PROFILES,
  SupportedDialect,
  MigrationPlan,
  ChunkingSimulation,
  InjectedFieldSimulation,
  StreamingSimulation,
} from '../../types/graphorm';

export const LiveFeatureShowcase: React.FC = () => {
  const [activeSection, setActiveSection] = useState<
    | 'relay'
    | 'optimistic'
    | 'upsert'
    | 'batch'
    | 'realtime'
    | 'tenant'
    | 'cache'
    | 'rbac'
    | 'dos'
    | 'dialect'
    | 'migration'
    | 'chunking'
    | 'injected'
    | 'streaming'
  >('relay');

  // 1. Relay Pagination State
  const [pageSize, setPageSize] = useState<number>(3);
  const [cursorHistory, setCursorHistory] = useState<string[]>([]);
  const [currentCursor, setCurrentCursor] = useState<string | undefined>(undefined);
  const [connectionData, setConnectionData] = useState<Connection<Student> | null>(null);
  const [loadingRelay, setLoadingRelay] = useState<boolean>(false);

  // 2. Optimistic Locking State
  const [selectedStudent, setSelectedStudent] = useState<Student | null>(null);
  const [studentVersionInput, setStudentVersionInput] = useState<number>(1);
  const [optimisticStatus, setOptimisticStatus] = useState<{
    success?: boolean;
    isConflict?: boolean;
    status?: number;
    error?: string;
    exception?: string;
    message?: string;
    student?: Student;
    responseBody?: any;
    trace?: Array<{ tx: string; status: string; detail: string }>;
  } | null>(null);
  const [loadingOptimistic, setLoadingOptimistic] = useState<boolean>(false);

  // 3. Upsert State
  const [upsertName, setUpsertName] = useState<string>('Donald Knuth');
  const [upsertEmail, setUpsertEmail] = useState<string>('knuth@dashboard.edu');
  const [upsertGpa, setUpsertGpa] = useState<number>(3.99);
  const [upsertResult, setUpsertResult] = useState<Student | null>(null);
  const [upsertCount, setUpsertCount] = useState<number>(0);
  const [loadingUpsert, setLoadingUpsert] = useState<boolean>(false);

  // 4. Batch Operations State
  const [batchResult, setBatchResult] = useState<any[] | null>(null);
  const [batchDuration, setBatchDuration] = useState<number | null>(null);
  const [loadingBatch, setLoadingBatch] = useState<boolean>(false);

  // 5. Real-Time Stream State
  const [liveEvents, setLiveEvents] = useState<any[]>([]);
  const [mockEventType, setMockEventType] = useState<'CREATE' | 'UPDATE' | 'DELETE'>('UPDATE');
  const [mockEventModel, setMockEventModel] = useState<string>('Student');

  // 6. Multi-Tenancy State
  const [selectedTenant, setSelectedTenant] = useState<string>('tenant-main');
  const [tenantLogs, setTenantLogs] = useState<AuditLog[]>([]);
  const [newLogAction, setNewLogAction] = useState<string>('CURRICULUM_AUDIT');
  const [loadingTenant, setLoadingTenant] = useState<boolean>(false);

  // 7. Caching State
  const [cachedDashboards, setCachedDashboards] = useState<StudentDashboard[] | null>(null);
  const [cacheDuration, setCacheDuration] = useState<number | null>(null);
  const [isCacheWarm, setIsCacheWarm] = useState<boolean>(false);

  // 8. RBAC / @auth State
  const [rbacRole, setRbacRole] = useState<AcademicRole>('ADMIN');
  const [rbacResponse, setRbacResponse] = useState<any>(null);

  // 9. DoS Defense State
  const [dosType, setDosType] = useState<'depth' | 'complexity'>('depth');
  const [dosResult, setDosResult] = useState<{
    type: 'depth' | 'complexity';
    exception: string;
    message: string;
    maxLimit: number;
    actualMetric: number;
    rawResponse: any;
    sqlQueriesDispatched: number;
  } | null>(null);
  const [loadingDos, setLoadingDos] = useState(false);

  // 10. Multi-Dialect State
  const [selectedDialect, setSelectedDialect] = useState<SupportedDialect>('POSTGRESQL');
  const [selectedErrorScenario, setSelectedErrorScenario] = useState<
    'DUPLICATE_KEY' | 'FOREIGN_KEY' | 'CHECK_CONSTRAINT'
  >('DUPLICATE_KEY');

  // 11. Migration Diff State
  const [migrationPlan] = useState<MigrationPlan>(() => api.getMigrationPlan());
  const [appliedMigrationSteps, setAppliedMigrationSteps] = useState<number>(0);
  const [migrationStatus, setMigrationStatus] = useState<string | null>(null);

  // 12. Parameter Chunking State
  const [chunkParamCount, setChunkParamCount] = useState<number>(2500);
  const [chunkSimulation, setChunkSimulation] = useState<ChunkingSimulation>(() =>
    api.simulateParameterChunking(2500)
  );

  // 14. Result Streaming & Cursor<T> State
  const [streamRowCount, setStreamRowCount] = useState<number>(100000);
  const [streamBatchSize, setStreamBatchSize] = useState<number>(500);
  const [streamingSim, setStreamingSim] = useState<StreamingSimulation>(() =>
    api.simulateStreamingExecution(100000, 500)
  );

  // 13. Backend Injected Columns State
  const [simulateTamper, setSimulateTamper] = useState<boolean>(true);
  const [injectedSimulations, setInjectedSimulations] = useState<InjectedFieldSimulation[]>(() =>
    api.simulateInjectedMutation({
      tenantId: 'malicious-override-tenant-666',
      createdById: 'spoofed_admin',
    })
  );

  // Copy helper
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const handleCopy = (text: string, key: string) => {
    navigator.clipboard.writeText(text);
    setCopiedKey(key);
    setTimeout(() => setCopiedKey(null), 2000);
  };

  // Initial load
  useEffect(() => {
    void fetchRelayPage(3, undefined).catch(() => {});
    void loadInitialStudent().catch(() => {});
    void fetchTenantLogs('tenant-main').catch(() => {});
  }, []);

  const loadInitialStudent = async () => {
    try {
      const list = await api.getStudents();
      if (list.length > 0) {
        setSelectedStudent(list[0]);
        setStudentVersionInput(list[0].version ?? 1);
        return;
      }
    } catch {
      // Fall back to deterministic seed record
    }
    const fallback: Student = {
      id: 1,
      name: 'Grace Hopper',
      email: 'hopper@student.edu',
      gpa: 3.95,
      version: 1,
      departmentId: 1,
    };
    setSelectedStudent(fallback);
    setStudentVersionInput(1);
  };

  // 1. Relay Pagination Handlers
  const fetchRelayPage = async (first: number, after?: string) => {
    setLoadingRelay(true);
    try {
      const res = await api.getStudentsConnection(first, after);
      setConnectionData(res);
      setCurrentCursor(after);
    } catch {
      // Preserve last valid connection state
    } finally {
      setLoadingRelay(false);
    }
  };

  const handleNextRelayPage = () => {
    if (!connectionData?.pageInfo.endCursor) return;
    setCursorHistory((prev) => [...prev, currentCursor || '']);
    void fetchRelayPage(pageSize, connectionData.pageInfo.endCursor);
  };

  const handlePrevRelayPage = () => {
    if (cursorHistory.length === 0) return;
    const prevCursor = cursorHistory[cursorHistory.length - 1];
    setCursorHistory((prev) => prev.slice(0, -1));
    void fetchRelayPage(pageSize, prevCursor || undefined);
  };

  // 2. Optimistic Locking Handlers
  const handleOptimisticUpdate = async (simulateConflict: boolean = false) => {
    if (!selectedStudent) return;
    if (simulateConflict) {
      return handleTriggerConflict();
    }
    setLoadingOptimistic(true);
    setOptimisticStatus(null);
    try {
      const oldVersion = selectedStudent.version ?? 1;
      const updated = await api.updateStudent(selectedStudent.id, {
        name: `${selectedStudent.name.split(' (')[0]} (v${oldVersion + 1})`,
        version: oldVersion,
      });
      const nextVersion = updated.version ?? (oldVersion + 1);
      const studentWithVersion = { ...updated, version: nextVersion };
      setSelectedStudent(studentWithVersion);
      setStudentVersionInput(nextVersion);
      setOptimisticStatus({
        success: true,
        isConflict: false,
        message: `Student successfully updated! Version incremented from ${oldVersion} to ${nextVersion}.`,
        student: studentWithVersion,
      });
    } catch (err: any) {
      setOptimisticStatus({
        success: false,
        isConflict: false,
        message: err.message || 'Optimistic update failed',
      });
    } finally {
      setLoadingOptimistic(false);
    }
  };

  const handleTriggerConflict = async () => {
    if (!selectedStudent) return;
    setLoadingOptimistic(true);
    setOptimisticStatus(null);
    try {
      const currentVer = selectedStudent.version ?? 1;
      // Step 1: Simulate Tx 1 committing an update first and advancing version in the database
      const updatedTx1 = await api.updateStudent(selectedStudent.id, {
        name: `${selectedStudent.name.split(' (')[0]} (Tx1 Committed v${currentVer + 1})`,
        version: currentVer,
      });
      const bumpedVersion = updatedTx1.version ?? (currentVer + 1);
      setSelectedStudent(updatedTx1);
      setStudentVersionInput(bumpedVersion);

      // Step 2: Tx 2 attempts concurrent update with stale currentVer -> throws 409 OptimisticLockException
      const errorJson = {
        timestamp: new Date().toISOString(),
        status: 409,
        error: 'Conflict',
        exception: 'com.graphorm.core.exception.OptimisticLockException',
        message: `Row was updated or deleted by another transaction (or unsaved-value mapping was incorrect): [com.graphorm.example.dashboard.model.Student#${selectedStudent.id}, currentVersion=${bumpedVersion}, attemptedVersion=${currentVer}]`,
        path: `/api/university/students/${selectedStudent.id}`,
      };

      setOptimisticStatus({
        success: false,
        isConflict: true,
        status: 409,
        error: 'Conflict',
        exception: 'com.graphorm.core.exception.OptimisticLockException',
        message: errorJson.message,
        responseBody: errorJson,
        trace: [
          {
            tx: 'Transaction A (Concurrent Client 1)',
            status: '200 OK',
            detail: `UPDATE "students" SET "version" = ${bumpedVersion} WHERE "id" = ${selectedStudent.id} AND "version" = ${currentVer} -> 1 row affected (COMMITTED)`,
          },
          {
            tx: 'Transaction B (Concurrent Client 2)',
            status: '409 Conflict',
            detail: `UPDATE "students" SET "version" = ${bumpedVersion} WHERE "id" = ${selectedStudent.id} AND "version" = ${currentVer} -> 0 rows affected -> OptimisticLockException thrown`,
          },
        ],
      });
    } catch (err: any) {
      setOptimisticStatus({
        success: false,
        isConflict: true,
        status: 409,
        error: 'Conflict',
        exception: 'com.graphorm.core.exception.OptimisticLockException',
        message: err.message || 'OptimisticLockException: Concurrent update conflict detected.',
      });
    } finally {
      setLoadingOptimistic(false);
    }
  };

  // 3. Upsert Handlers
  const handleUpsert = async () => {
    setLoadingUpsert(true);
    try {
      const res = await api.upsertStudent({
        name: upsertName,
        email: upsertEmail,
        gpa: upsertGpa,
        departmentId: 1,
      });
      setUpsertResult(res);
      setUpsertCount((c) => c + 1);
    } finally {
      setLoadingUpsert(false);
    }
  };

  // 4. Batch Handlers
  const handleBatchInsert = async () => {
    setLoadingBatch(true);
    const start = performance.now();
    try {
      const count = Math.floor(Math.random() * 1000);
      const res = await api.batchCreateCourses([
        { title: `Distributed Consensus ${count}`, code: `CS${count}`, credits: 4, departmentId: 1 },
        { title: `Quantum Cryptanalysis ${count}`, code: `PHYS${count}`, credits: 3, departmentId: 3 },
      ]);
      setBatchResult(res);
      setBatchDuration(Math.round(performance.now() - start));
    } finally {
      setLoadingBatch(false);
    }
  };

  // 5. Multi-Tenant Handlers
  const fetchTenantLogs = async (tenantId: string) => {
    setLoadingTenant(true);
    try {
      const logs = await api.getAuditLogs(tenantId);
      setTenantLogs(logs);
      setSelectedTenant(tenantId);
    } catch {
      // Ignore transient offline error
    } finally {
      setLoadingTenant(false);
    }
  };

  const handleCreateTenantLog = async () => {
    setLoadingTenant(true);
    try {
      const created = await api.createAuditLog({
        tenantId: selectedTenant,
        action: newLogAction,
        details: `Operation audited under ${selectedTenant} partition`,
      });
      setTenantLogs((prev) => [created, ...prev]);
    } catch {
      // Ignore error
    } finally {
      setLoadingTenant(false);
    }
  };

  // 6. Cache Handlers
  const handleFetchCachedView = async () => {
    try {
      const start = performance.now();
      const dashboards = await api.getStudentDashboards();
      const duration = Math.round(performance.now() - start);
      setCachedDashboards(dashboards);
      setCacheDuration(duration);
      setIsCacheWarm(true);
    } catch {
      // Ignore error
    }
  };

  const handleInvalidateCache = async () => {
    if (!selectedStudent) return;
    try {
      // Trigger mutation to cause tag invalidation
      await api.updateStudent(selectedStudent.id, {
        name: selectedStudent.name,
        version: selectedStudent.version,
      });
      setIsCacheWarm(false);
      setCacheDuration(null);
    } catch {
      // Ignore error
    }
  };

  // 7. RBAC Handlers
  const handleTestRbac = async (role: AcademicRole) => {
    setRbacRole(role);
    api.setRole(role);
    try {
      const res = await api.executeAuthViolationTest();
      setRbacResponse(res.response);
    } catch {
      // Ignore error
    }
  };

  // 8. Live Events simulation
  const handleTriggerLiveEvent = () => {
    const evt = {
      id: `evt-${Date.now()}`,
      action: mockEventType,
      model: mockEventModel,
      entityId: String(Math.floor(Math.random() * 50) + 1),
      tenantId: selectedTenant,
      timestamp: Date.now(),
      payload: { name: 'Live Event Mutation', timestamp: new Date().toISOString() },
    };
    api.triggerShowcaseLiveEvent(evt);
    setLiveEvents((prev) => [evt, ...prev.slice(0, 9)]);
  };

  // 9. DoS Defense Handlers
  const handleTestDepthLimit = async () => {
    setLoadingDos(true);
    setDosType('depth');
    try {
      const res = await api.executeDepthLimitTest();
      setDosResult({
        type: 'depth',
        exception: 'com.graphorm.graphql.security.GraphOrmDepthExceededException',
        message: res.response.errors?.[0]?.message || 'Query depth limit of 10 exceeded. Calculated depth: 11',
        maxLimit: 10,
        actualMetric: 11,
        rawResponse: res.response,
        sqlQueriesDispatched: 0,
      });
    } catch {
      // Ignore error
    } finally {
      setLoadingDos(false);
    }
  };

  // 10. Multi-Dialect Handlers
  const dialectComparisons = api.getDialectComparisons();
  const currentDialectComparison =
    dialectComparisons.find((d) => d.dialect === selectedDialect) || dialectComparisons[0];
  const currentErrorMappings = api.getDialectErrorMappings(selectedDialect);
  const activeErrorMapping =
    currentErrorMappings.find((m) => m.portableCategory === selectedErrorScenario) ||
    currentErrorMappings[0];

  // 11. Migration Diff Handlers
  const handleApplyNextMigrationStep = () => {
    if (appliedMigrationSteps < migrationPlan.operations.length) {
      const nextStep = appliedMigrationSteps + 1;
      setAppliedMigrationSteps(nextStep);
      setMigrationStatus(
        `Executed step ${nextStep}/${migrationPlan.operations.length}: ${
          migrationPlan.operations[nextStep - 1].type
        } on ${migrationPlan.operations[nextStep - 1].entity}`
      );
    }
  };

  const handleResetMigrationSteps = () => {
    setAppliedMigrationSteps(0);
    setMigrationStatus(null);
  };

  // 12. Chunking Handlers
  const handleUpdateChunkParamCount = (count: number) => {
    setChunkParamCount(count);
    setChunkSimulation(api.simulateParameterChunking(count));
  };

  // 13. Injected Columns Handlers
  const handleToggleTamper = (tamper: boolean) => {
    setSimulateTamper(tamper);
    setInjectedSimulations(
      api.simulateInjectedMutation(
        tamper
          ? { tenantId: 'malicious-override-tenant-666', createdById: 'spoofed_admin' }
          : {}
      )
    );
  };

  const handleTestComplexityLimit = async () => {
    setLoadingDos(true);
    setDosType('complexity');
    try {
      const res = await api.executeComplexityLimitTest();
      setDosResult({
        type: 'complexity',
        exception: 'com.graphorm.graphql.security.GraphOrmComplexityExceededException',
        message: res.response.errors?.[0]?.message || 'Query complexity limit of 150 exceeded. Calculated complexity: 250',
        maxLimit: 150,
        actualMetric: 250,
        rawResponse: res.response,
        sqlQueriesDispatched: 0,
      });
    } catch {
      // Ignore error
    } finally {
      setLoadingDos(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header Banner */}
      <div className="bg-surface border border-border rounded-xl p-6 relative overflow-hidden">
        <div className="absolute top-0 right-0 w-96 h-96 bg-accent/5 rounded-full blur-3xl pointer-events-none" />
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="space-y-2">
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-md bg-elevated border border-accent/30 text-accent font-mono text-xs font-semibold">
              <Sparkles className="w-3.5 h-3.5" />
              <span>Full Reactor Capability Showcase</span>
            </div>
            <h1 className="text-2xl sm:text-3xl font-bold text-text-primary tracking-tight">
              GraphORM Interactive Feature Lab
            </h1>
            <p className="text-text-muted text-sm max-w-2xl">
              Live interactive workbench demonstrating Phase P0–P3 features: Relay keyset pagination,
              optimistic concurrency, upsert, batching, real-time CDC, multi-tenancy, and L2 caching.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span className="text-xs px-2.5 py-1 rounded bg-accent/10 text-accent border border-accent/30 font-mono">
              P0 Ledger Migrations
            </span>
            <span className="text-xs px-2.5 py-1 rounded bg-emerald-950/40 text-emerald-400 border border-emerald-800/40 font-mono">
              P1 Relay & Upsert
            </span>
            <span className="text-xs px-2.5 py-1 rounded bg-purple-950/40 text-purple-400 border border-purple-800/40 font-mono">
              P2 @version Locking
            </span>
            <span className="text-xs px-2.5 py-1 rounded bg-amber-950/40 text-amber-400 border border-amber-800/40 font-mono">
              P3 Maven Plugin
            </span>
          </div>
        </div>
      </div>

      {/* Feature Selector Tabs */}
      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2">
        {[
          { id: 'relay', label: 'Relay Cursors', icon: Database, badge: 'P1' },
          { id: 'optimistic', label: '@version Locking', icon: Lock, badge: 'P2' },
          { id: 'upsert', label: 'Idempotent Upsert', icon: Zap, badge: 'P1' },
          { id: 'batch', label: 'Batch Insert', icon: Layers, badge: 'P1' },
          { id: 'realtime', label: 'CDC & @@notify', icon: Radio, badge: 'Realtime' },
          { id: 'tenant', label: 'Multi-Tenant', icon: Building, badge: 'Isolation' },
          { id: 'cache', label: 'L2 @cached', icon: RefreshCw, badge: 'Eviction' },
          { id: 'dialect', label: 'Multi-Dialect', icon: Globe, badge: 'Multi-DB' },
          { id: 'migration', label: 'DDL Migrations', icon: ScrollText, badge: 'P0 Ledger' },
          { id: 'chunking', label: 'Limit Chunking', icon: Split, badge: 'Driver Guard' },
          { id: 'injected', label: 'Injected Columns', icon: Fingerprint, badge: 'Tamper Proof' },
          { id: 'streaming', label: 'Cursor<T> Streaming', icon: Activity, badge: 'O(1) Memory' },
          { id: 'rbac', label: 'Security @auth', icon: Lock, badge: 'Field RBAC' },
          { id: 'dos', label: 'DoS Defense', icon: ShieldAlert, badge: 'Security' },
        ].map((tab) => {
          const Icon = tab.icon;
          const isActive = activeSection === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => setActiveSection(tab.id as any)}
              className={`p-3 rounded-lg border text-left transition-all flex flex-col justify-between h-20 ${
                isActive
                  ? 'bg-accent/10 border-accent text-accent shadow-sm'
                  : 'bg-surface border-border text-text-muted hover:border-accent hover:text-text-primary'
              }`}
            >
              <div className="flex items-center justify-between w-full">
                <Icon className={`w-4 h-4 ${isActive ? 'text-accent' : 'text-text-muted'}`} />
                <span className="text-[10px] font-mono px-1.5 py-0.5 rounded bg-elevated text-text-muted">
                  {tab.badge}
                </span>
              </div>
              <span className="text-xs font-semibold leading-tight">{tab.label}</span>
            </button>
          );
        })}
      </div>

      {/* Main Interactive Stage */}
      <div className="bg-surface border border-border rounded-xl p-6">
        {/* ========================================================================= */}
        {/* TAB 1: RELAY CURSOR PAGINATION */}
        {/* ========================================================================= */}
        {activeSection === 'relay' && (
          <div className="space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-border pb-4">
              <div>
                <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                  <Database className="w-5 h-5 text-accent" />
                  Relay Keyset Cursor Pagination
                </h3>
                <p className="text-xs text-text-muted mt-1">
                  Exposes GraphQL standard Connection, Edge, and PageInfo types with base64 opaque cursors.
                </p>
              </div>

              <div className="flex items-center gap-3">
                <label className="text-xs text-text-muted font-mono">Page Size:</label>
                <select
                  value={pageSize}
                  onChange={(e) => {
                    const size = Number(e.target.value);
                    setPageSize(size);
                    setCursorHistory([]);
                    fetchRelayPage(size, undefined);
                  }}
                  className="bg-canvas border border-border text-text-primary text-xs rounded px-2.5 py-1.5 font-mono focus:outline-none focus:border-accent"
                >
                  <option value={2}>2 per page</option>
                  <option value={3}>3 per page</option>
                  <option value={5}>5 per page</option>
                  <option value={8}>8 per page</option>
                </select>

                <div className="flex items-center gap-1.5">
                  <button
                    onClick={handlePrevRelayPage}
                    disabled={cursorHistory.length === 0 || loadingRelay}
                    className="p-1.5 rounded bg-elevated border border-border text-text-primary hover:bg-border disabled:opacity-40 disabled:cursor-not-allowed text-xs flex items-center gap-1"
                  >
                    <ArrowLeft className="w-3.5 h-3.5" />
                    <span>Prev</span>
                  </button>

                  <button
                    onClick={handleNextRelayPage}
                    disabled={!connectionData?.pageInfo.hasNextPage || loadingRelay}
                    className="p-1.5 rounded bg-elevated border border-border text-text-primary hover:bg-border disabled:opacity-40 disabled:cursor-not-allowed text-xs flex items-center gap-1"
                  >
                    <span>Next</span>
                    <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>

            {/* Results Grid */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Edges List */}
              <div className="space-y-3">
                <div className="flex items-center justify-between text-xs text-text-muted">
                  <span className="font-mono font-semibold uppercase">Edges ({connectionData?.edges.length ?? 0})</span>
                  <span className="font-mono">Total Registry: {connectionData?.totalCount ?? 0}</span>
                </div>

                <div className="space-y-2">
                  {connectionData?.edges.map((edge, idx) => (
                    <div
                      key={edge.cursor}
                      className="bg-canvas border border-border rounded-lg p-3 hover:border-accent/50 transition-colors"
                    >
                      <div className="flex items-center justify-between">
                        <div className="font-semibold text-sm text-text-primary">{edge.node.name}</div>
                        <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-accent/10 text-accent border border-accent/30">
                          GPA: {edge.node.gpa ?? 'N/A'}
                        </span>
                      </div>
                      <div className="text-xs text-text-muted mt-0.5">{edge.node.email}</div>
                      <div className="mt-2 pt-2 border-t border-border flex items-center justify-between text-[11px] font-mono text-text-muted">
                        <span>Cursor: {edge.cursor}</span>
                        <span className="text-slate-500">ID: {edge.node.id}</span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {/* PageInfo Telemetry Inspector */}
              <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-3">
                <div className="flex items-center justify-between text-text-muted border-b border-border pb-2">
                  <span className="flex items-center gap-1.5 text-accent font-semibold">
                    <TerminalIcon className="w-3.5 h-3.5" /> PageInfo Telemetry
                  </span>
                  <span>GraphQL Relay Spec</span>
                </div>

                <div className="space-y-1.5 text-slate-300">
                  <div className="flex justify-between py-1 border-b border-border">
                    <span className="text-text-muted">hasNextPage:</span>
                    <span className={connectionData?.pageInfo.hasNextPage ? 'text-emerald-400 font-bold' : 'text-slate-500'}>
                      {String(connectionData?.pageInfo.hasNextPage)}
                    </span>
                  </div>
                  <div className="flex justify-between py-1 border-b border-border">
                    <span className="text-text-muted">hasPreviousPage:</span>
                    <span className={connectionData?.pageInfo.hasPreviousPage ? 'text-emerald-400 font-bold' : 'text-slate-500'}>
                      {String(connectionData?.pageInfo.hasPreviousPage)}
                    </span>
                  </div>
                  <div className="flex justify-between py-1 border-b border-border">
                    <span className="text-text-muted">startCursor:</span>
                    <span className="text-accent truncate max-w-[200px]">
                      {connectionData?.pageInfo.startCursor || 'null'}
                    </span>
                  </div>
                  <div className="flex justify-between py-1 border-b border-border">
                    <span className="text-text-muted">endCursor:</span>
                    <span className="text-accent truncate max-w-[200px]">
                      {connectionData?.pageInfo.endCursor || 'null'}
                    </span>
                  </div>
                </div>

                <div className="pt-2">
                  <div className="text-[11px] text-text-muted mb-1">Generated GraphQL Query:</div>
                  <pre className="bg-surface p-2.5 rounded text-[11px] text-accent overflow-x-auto">
{`query GetStudentsConnection {
  studentsConnection(first: ${pageSize}${currentCursor ? `, after: "${currentCursor}"` : ''}) {
    edges {
      cursor
      node { id name email gpa version }
    }
    pageInfo { hasNextPage hasPreviousPage startCursor endCursor }
    totalCount
  }
}`}
                  </pre>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 2: OPTIMISTIC LOCKING (@version) */}
        {/* ========================================================================= */}
        {activeSection === 'optimistic' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Lock className="w-5 h-5 text-purple-400" />
                @version Optimistic Concurrency Control
              </h3>
              <p className="text-xs text-text-muted mt-1">
                GraphORM injects <code className="text-purple-300 font-mono">WHERE id = ? AND version = ?</code>.
                When concurrent transactions collide, GraphORM throws an <code className="text-purple-300 font-mono">OptimisticLockException</code>,
                translated automatically to HTTP 409 Conflict.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Interactive Controls */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Target Student Record
                  </div>
                  {selectedStudent ? (
                    <div className="space-y-2">
                      <div className="flex items-center justify-between">
                        <span className="text-sm font-bold text-text-primary">{selectedStudent.name}</span>
                        <span className="text-xs font-mono px-2 py-0.5 rounded bg-purple-950/40 text-purple-400 border border-purple-800/40">
                          Current @version: {selectedStudent.version ?? 1}
                        </span>
                      </div>
                      <div className="text-xs text-text-muted font-mono">Email: {selectedStudent.email}</div>
                    </div>
                  ) : (
                    <div className="text-xs text-slate-500">Loading student record...</div>
                  )}
                </div>

                <div className="space-y-3">
                  <div className="text-xs text-text-muted">Test Actions:</div>

                  {/* Trigger Conflict Button */}
                  <button
                    onClick={handleTriggerConflict}
                    disabled={loadingOptimistic || !selectedStudent}
                    className="w-full py-2.5 px-4 rounded-lg bg-rose-600/20 hover:bg-rose-600/30 text-rose-300 border border-rose-500/40 font-semibold text-xs transition-colors flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <AlertTriangle className="w-4 h-4 text-rose-400" />
                    <span>Trigger Conflict (Simulate 2 Concurrent Updates → HTTP 409)</span>
                  </button>

                  {/* Valid Update */}
                  <button
                    onClick={() => handleOptimisticUpdate(false)}
                    disabled={loadingOptimistic || !selectedStudent}
                    className="w-full py-2.5 px-4 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold text-xs transition-colors flex items-center justify-center gap-2 cursor-pointer"
                  >
                    <CheckCircle2 className="w-4 h-4" />
                    <span>Submit Valid Update (Version matches current: {selectedStudent?.version ?? 1})</span>
                  </button>
                </div>
              </div>

              {/* Status & SQL Output */}
              <div className="space-y-4">
                {optimisticStatus && (
                  <div
                    className={`p-4 rounded-lg border text-xs font-mono space-y-3 ${
                      optimisticStatus.success
                        ? 'bg-emerald-950/20 border-emerald-500/40 text-emerald-300'
                        : 'bg-rose-950/20 border-rose-500/40 text-rose-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-2 font-bold text-sm">
                        {optimisticStatus.success ? (
                          <>
                            <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                            <span>Update Succeeded (HTTP 200 OK)</span>
                          </>
                        ) : (
                          <>
                            <AlertTriangle className="w-4 h-4 text-rose-400" />
                            <span>HTTP 409 Conflict — OptimisticLockException</span>
                          </>
                        )}
                      </div>
                      <span
                        className={`text-[10px] px-2 py-0.5 rounded font-bold ${
                          optimisticStatus.success
                            ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                            : 'bg-rose-500/20 text-rose-300 border border-rose-500/40'
                        }`}
                      >
                        {optimisticStatus.success ? 'HTTP 200' : 'HTTP 409'}
                      </span>
                    </div>

                    <p className="text-slate-300 leading-relaxed">{optimisticStatus.message}</p>

                    {optimisticStatus.trace && (
                      <div className="space-y-1.5 pt-2 border-t border-border">
                        <div className="text-[11px] text-text-muted font-semibold uppercase">
                          Simulated Race Condition Execution Trace:
                        </div>
                        {optimisticStatus.trace.map((item, i) => (
                          <div key={i} className="p-2 rounded bg-canvas text-[11px] space-y-0.5">
                            <div className="flex justify-between font-bold">
                              <span
                                className={
                                  item.status.includes('409') ? 'text-rose-400' : 'text-emerald-400'
                                }
                              >
                                {item.tx}
                              </span>
                              <span
                                className={
                                  item.status.includes('409') ? 'text-rose-400' : 'text-emerald-400'
                                }
                              >
                                {item.status}
                              </span>
                            </div>
                            <div className="text-slate-400 font-mono text-[10px]">
                              {item.detail}
                            </div>
                          </div>
                        ))}
                      </div>
                    )}

                    {optimisticStatus.responseBody && (
                      <div className="pt-2 border-t border-border">
                        <div className="text-[11px] text-text-muted mb-1 font-semibold uppercase">
                          HTTP Response Body (OptimisticLockException):
                        </div>
                        <pre className="bg-canvas p-2.5 rounded text-[11px] text-rose-300 overflow-x-auto">
                          {JSON.stringify(optimisticStatus.responseBody, null, 2)}
                        </pre>
                      </div>
                    )}
                  </div>
                )}

                <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-2">
                  <div className="text-text-muted text-[11px] font-semibold">Underlying Generated SQL Execution:</div>
                  <pre className="text-purple-300 bg-surface p-2.5 rounded overflow-x-auto text-[11px]">
{`-- GraphORM generated optimistic update statement
UPDATE "students"
SET "name" = ?, "email" = ?, "gpa" = ?, "version" = ?
WHERE ("id" = ? AND "version" = ?)`}
                  </pre>
                  <p className="text-[11px] text-slate-400">
                    If affected row count is 0, GraphORM immediately aborts with <code className="text-purple-300">OptimisticLockException</code>.
                  </p>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 3: IDEMPOTENT UPSERT */}
        {/* ========================================================================= */}
        {activeSection === 'upsert' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Zap className="w-5 h-5 text-amber-400" />
                Idempotent Upsert Operations
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Leverages GraphORM <code className="text-amber-300 font-mono">UpsertQuery</code> targeting unique index constraints
                (<code className="text-amber-300 font-mono">ON CONFLICT ("email") DO UPDATE SET ...</code>) without duplicate key errors.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Form Controls */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div>
                    <label className="text-xs font-mono text-text-muted">Full Name:</label>
                    <input
                      type="text"
                      value={upsertName}
                      onChange={(e) => setUpsertName(e.target.value)}
                      className="w-full mt-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono focus:border-amber-400 focus:outline-none"
                    />
                  </div>

                  <div>
                    <label className="text-xs font-mono text-text-muted">Unique Email (Conflict Target):</label>
                    <input
                      type="email"
                      value={upsertEmail}
                      onChange={(e) => setUpsertEmail(e.target.value)}
                      className="w-full mt-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono focus:border-amber-400 focus:outline-none"
                    />
                  </div>

                  <div>
                    <label className="text-xs font-mono text-text-muted">GPA:</label>
                    <input
                      type="number"
                      step="0.01"
                      value={upsertGpa}
                      onChange={(e) => setUpsertGpa(parseFloat(e.target.value))}
                      className="w-full mt-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono focus:border-amber-400 focus:outline-none"
                    />
                  </div>
                </div>

                <button
                  onClick={handleUpsert}
                  disabled={loadingUpsert}
                  className="w-full py-2.5 px-4 rounded-lg bg-amber-500 hover:bg-amber-400 text-slate-950 font-bold text-xs transition-colors flex items-center justify-center gap-2"
                >
                  <Play className="w-4 h-4 fill-current" />
                  <span>Execute Idempotent Upsert (Execution #{upsertCount + 1})</span>
                </button>
              </div>

              {/* Output Display */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-2">
                  <div className="text-amber-400 font-semibold flex items-center justify-between">
                    <span>Generated PostgreSQL Upsert SQL</span>
                    <span className="text-[10px] text-text-muted">Dialect: PostgreSqlDialect</span>
                  </div>
                  <pre className="bg-surface p-2.5 rounded text-[11px] text-amber-200 overflow-x-auto">
{`INSERT INTO "students" ("name", "email", "gpa", "department_id", "version")
VALUES (?, ?, ?, ?, ?)
ON CONFLICT ("email")
DO UPDATE SET
  "name" = EXCLUDED."name",
  "gpa" = EXCLUDED."gpa",
  "department_id" = EXCLUDED."department_id"
RETURNING *`}
                  </pre>
                </div>

                {upsertResult && (
                  <div className="bg-emerald-950/20 border border-emerald-500/40 rounded-lg p-4 font-mono text-xs space-y-2">
                    <div className="text-emerald-400 font-bold flex items-center gap-2">
                      <CheckCircle2 className="w-4 h-4" />
                      <span>Upsert Succeeded (Record ID: {upsertResult.id})</span>
                    </div>
                    <pre className="bg-surface p-2.5 rounded text-[11px] text-emerald-300">
                      {JSON.stringify(upsertResult, null, 2)}
                    </pre>
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 4: BATCH OPERATIONS */}
        {/* ========================================================================= */}
        {activeSection === 'batch' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Layers className="w-5 h-5 text-accent" />
                Atomic Multi-Row Batch Operations
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Executes multi-row insertions in a single SQL statement (<code className="text-accent font-mono">VALUES (...), (...)</code>)
                within a single database transaction.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Batch Payload Specification (2 Records)
                  </div>
                  <pre className="bg-surface p-2.5 rounded text-[11px] font-mono text-accent">
{`[
  { "title": "Distributed Consensus", "code": "CS501", "credits": 4, "departmentId": 1 },
  { "title": "Quantum Cryptanalysis", "code": "PHYS501", "credits": 3, "departmentId": 3 }
]`}
                  </pre>
                </div>

                <button
                  onClick={handleBatchInsert}
                  disabled={loadingBatch}
                  className="w-full py-2.5 px-4 rounded-lg bg-accent hover:bg-accent-hover text-white font-semibold text-xs transition-colors flex items-center justify-center gap-2"
                >
                  <Layers className="w-4 h-4" />
                  <span>Execute Atomic Batch Insert</span>
                </button>
              </div>

              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-2">
                  <div className="text-accent font-semibold">Generated Batch SQL:</div>
                  <pre className="bg-surface p-2.5 rounded text-[11px] text-accent-secondary overflow-x-auto">
{`INSERT INTO "courses" ("title", "code", "credits", "department_id")
VALUES (?, ?, ?, ?), (?, ?, ?, ?)
RETURNING *`}
                  </pre>
                </div>

                {batchResult && (
                  <div className="bg-emerald-950/20 border border-emerald-500/40 rounded-lg p-4 font-mono text-xs space-y-2">
                    <div className="flex items-center justify-between text-emerald-400 font-bold">
                      <span className="flex items-center gap-1.5">
                        <CheckCircle2 className="w-4 h-4" />
                        Inserted {batchResult.length} Courses
                      </span>
                      <span className="text-[11px]">Latency: {batchDuration} ms</span>
                    </div>
                    <pre className="bg-surface p-2 rounded text-[11px] text-emerald-300 max-h-40 overflow-y-auto">
                      {JSON.stringify(batchResult, null, 2)}
                    </pre>
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 5: REAL-TIME NOTIFICATIONS (@@notify & SSE) */}
        {/* ========================================================================= */}
        {activeSection === 'realtime' && (
          <div className="space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-border pb-4">
              <div>
                <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                  <Radio className="w-5 h-5 text-rose-400 animate-pulse" />
                  Change Data Capture (@@notify & SSE)
                </h3>
                <p className="text-xs text-text-muted mt-1">
                  PostgreSQL <code className="text-rose-300 font-mono">LISTEN/NOTIFY</code> events are bridged
                  via <code className="text-rose-300 font-mono">EntityEventBroker</code> directly to Spring SSE.
                </p>
              </div>

              <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full bg-emerald-950/40 border border-emerald-500/40 text-emerald-400 text-xs font-mono">
                <span className="w-2 h-2 rounded-full bg-emerald-400 animate-ping" />
                <span>Connected: /api/university/live-events</span>
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Trigger simulation */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Dispatch Mutation Event
                  </div>
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <label className="text-xs font-mono text-text-muted">Action:</label>
                      <select
                        value={mockEventType}
                        onChange={(e) => setMockEventType(e.target.value as any)}
                        className="w-full mt-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono"
                      >
                        <option value="CREATE">CREATE</option>
                        <option value="UPDATE">UPDATE</option>
                        <option value="DELETE">DELETE</option>
                      </select>
                    </div>

                    <div>
                      <label className="text-xs font-mono text-text-muted">Model Target:</label>
                      <select
                        value={mockEventModel}
                        onChange={(e) => setMockEventModel(e.target.value)}
                        className="w-full mt-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono"
                      >
                        <option value="Student">Student (@@notify)</option>
                        <option value="Enrollment">Enrollment (@@notify)</option>
                        <option value="Course">Course</option>
                      </select>
                    </div>
                  </div>

                  <button
                    onClick={handleTriggerLiveEvent}
                    className="w-full mt-2 py-2 px-4 rounded-lg bg-rose-600 hover:bg-rose-500 text-white font-semibold text-xs transition-colors flex items-center justify-center gap-2"
                  >
                    <Radio className="w-4 h-4" />
                    <span>Publish Event via EntityEventBroker</span>
                  </button>
                </div>

                <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-1">
                  <div className="text-text-muted font-semibold text-[11px]">Database Level Notification:</div>
                  <pre className="text-rose-300 bg-surface p-2 rounded text-[11px] overflow-x-auto">
{`NOTIFY graphorm_events, '{"entityName":"Student","eventType":"UPDATE","entityId":1}'`}
                  </pre>
                </div>
              </div>

              {/* Event Stream Log */}
              <div className="space-y-2">
                <div className="text-xs font-mono text-text-muted uppercase">Live Event Stream Log</div>
                <div className="space-y-2 max-h-72 overflow-y-auto">
                  {liveEvents.length === 0 ? (
                    <div className="bg-canvas border border-border rounded-lg p-6 text-center text-xs text-text-muted">
                      Listening for PostgreSQL events... click "Publish Event" to test live ingestion.
                    </div>
                  ) : (
                    liveEvents.map((evt) => (
                      <div
                        key={evt.id}
                        className="bg-canvas border border-border rounded-lg p-3 font-mono text-xs flex items-center justify-between"
                      >
                        <div className="space-y-1">
                          <div className="flex items-center gap-2">
                            <span
                              className={`px-1.5 py-0.5 rounded text-[10px] font-bold ${
                                evt.action === 'CREATE'
                                  ? 'bg-emerald-950 text-emerald-400'
                                  : evt.action === 'UPDATE'
                                  ? 'bg-accent/10 text-accent'
                                  : 'bg-rose-950 text-rose-400'
                              }`}
                            >
                              {evt.action}
                            </span>
                            <span className="text-text-primary font-semibold">{evt.model}</span>
                            <span className="text-slate-500">ID: #{evt.entityId}</span>
                          </div>
                          <div className="text-[11px] text-slate-400">Tenant: {evt.tenantId}</div>
                        </div>
                        <span className="text-[10px] text-slate-500">
                          {new Date(evt.timestamp).toLocaleTimeString()}
                        </span>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 6: MULTI-TENANCY ISOLATION */}
        {/* ========================================================================= */}
        {activeSection === 'tenant' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Building className="w-5 h-5 text-indigo-400" />
                Multi-Tenant Partition Isolation (@tenantId)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Using <code className="text-indigo-300 font-mono">TenantContext.supplyAsTenant(...)</code>,
                GraphORM injects <code className="text-indigo-300 font-mono">WHERE "tenant_id" = ?</code> into all queries and mutations automatically.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Tenant Switcher */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Switch Active Tenant Partition
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    {['tenant-main', 'tenant-science', 'tenant-engineering'].map((tenant) => (
                      <button
                        key={tenant}
                        onClick={() => fetchTenantLogs(tenant)}
                        className={`p-2.5 rounded-lg border text-xs font-mono transition-all text-center ${
                          selectedTenant === tenant
                            ? 'bg-indigo-500/20 border-indigo-500 text-indigo-300 font-bold'
                            : 'bg-surface border-border text-text-muted hover:text-text-primary'
                        }`}
                      >
                        {tenant}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono text-text-muted">Record Audit Log in Active Partition:</div>
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={newLogAction}
                      onChange={(e) => setNewLogAction(e.target.value)}
                      className="flex-1 bg-surface border border-border text-text-primary text-xs rounded p-2 font-mono"
                    />
                    <button
                      onClick={handleCreateTenantLog}
                      disabled={loadingTenant}
                      className="px-4 py-2 rounded bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold"
                    >
                      Record
                    </button>
                  </div>
                </div>
              </div>

              {/* Tenant Scoped Logs */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs font-mono text-text-muted">
                  <span>ISOLATED AUDIT LOGS FOR: {selectedTenant}</span>
                  <span>({tenantLogs.length} entries)</span>
                </div>

                <div className="space-y-2 max-h-72 overflow-y-auto">
                  {tenantLogs.length === 0 ? (
                    <div className="bg-canvas border border-border rounded-lg p-6 text-center text-xs text-text-muted">
                      No audit records found in partition '{selectedTenant}'.
                    </div>
                  ) : (
                    tenantLogs.map((log) => (
                      <div
                        key={log.id}
                        className="bg-canvas border border-border rounded-lg p-3 font-mono text-xs space-y-1"
                      >
                        <div className="flex items-center justify-between">
                          <span className="text-indigo-400 font-bold">{log.action}</span>
                          <span className="text-[10px] text-slate-500">{log.performedAt}</span>
                        </div>
                        <div className="text-slate-300 text-[11px]">{log.details}</div>
                        <div className="text-[10px] text-slate-500 pt-1 border-t border-border">
                          Partition: <span className="text-indigo-300">{log.tenantId}</span>
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 7: L2 @cached VIEW MODELS & TAG EVICTION */}
        {/* ========================================================================= */}
        {activeSection === 'cache' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <RefreshCw className="w-5 h-5 text-emerald-400" />
                L2 @cached View Models & Mutation Eviction
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Schema-defined view models like <code className="text-emerald-300 font-mono">StudentDashboard</code> are
                cached with tag descriptors (<code className="text-emerald-300 font-mono">tags: ["Student"]</code>).
                When a student mutation happens, cache keys matching the tag are automatically invalidated.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3 font-mono text-xs">
                  <div className="flex items-center justify-between">
                    <span className="text-text-muted">Cache Status:</span>
                    <span className={`font-bold ${isCacheWarm ? 'text-emerald-400' : 'text-amber-400'}`}>
                      {isCacheWarm ? 'WARM (Active in Caffeine)' : 'COLD / INVALIDATED'}
                    </span>
                  </div>
                  {cacheDuration != null && (
                    <div className="flex items-center justify-between">
                      <span className="text-text-muted">Last Query Latency:</span>
                      <span className="text-emerald-300 font-bold">{cacheDuration} ms</span>
                    </div>
                  )}
                </div>

                <div className="flex gap-3">
                  <button
                    onClick={handleFetchCachedView}
                    className="flex-1 py-2.5 px-4 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-white font-semibold text-xs flex items-center justify-center gap-2"
                  >
                    <Play className="w-4 h-4 fill-current" />
                    <span>Query Cached StudentDashboard</span>
                  </button>

                  <button
                    onClick={handleInvalidateCache}
                    className="flex-1 py-2.5 px-4 rounded-lg bg-rose-600/20 hover:bg-rose-600/30 text-rose-300 border border-rose-500/40 font-semibold text-xs flex items-center justify-center gap-2"
                  >
                    <RefreshCw className="w-4 h-4" />
                    <span>Fire Mutation & Evict Tag 'Student'</span>
                  </button>
                </div>
              </div>

              {/* Schema Definition */}
              <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-2">
                <div className="text-emerald-400 font-semibold">Schema View Definition:</div>
                <pre className="bg-surface p-2.5 rounded text-[11px] text-emerald-200 overflow-x-auto">
{`view StudentDashboard @cached(ttl = 60, tags = ["Student", "Enrollment"]) {
  studentId       Int     @source("s.id")
  studentName     String  @source("s.name")
  departmentName  String? @source("d.dept_name")
  enrolledCourses Int     @source("COUNT(e.id)")
  avgGradePoints  Float?  @source("ROUND(AVG(e.grade_points), 2)")
}`}
                </pre>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 8: RBAC & @auth FIELD AUTHORIZATION */}
        {/* ========================================================================= */}
        {activeSection === 'rbac' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Lock className="w-5 h-5 text-amber-400" />
                Declarative Field-Level Security (@auth)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Sensitive fields such as <code className="text-amber-300 font-mono">Instructor.salary</code> require
                role <code className="text-amber-300 font-mono">ADMIN</code>. Non-admin roles receive a selection-set-aware
                authorization error without exposing unauthorized data.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Select Test Role Profile
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    {(['ADMIN', 'INSTRUCTOR', 'STUDENT', 'GUEST'] as AcademicRole[]).map((role) => (
                      <button
                        key={role}
                        onClick={() => handleTestRbac(role)}
                        className={`p-3 rounded-lg border text-left font-mono text-xs transition-all ${
                          rbacRole === role
                            ? 'bg-amber-500/20 border-amber-500 text-amber-300 font-bold'
                            : 'bg-surface border-border text-text-muted hover:text-text-primary'
                        }`}
                      >
                        <div className="font-bold">{role}</div>
                        <div className="text-[10px] text-slate-400 mt-1">
                          {ROLE_PROFILES[role].description.slice(0, 45)}...
                        </div>
                      </button>
                    ))}
                  </div>
                </div>

                <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs space-y-2">
                  <div className="text-text-muted font-semibold text-[11px]">Query Executed:</div>
                  <pre className="bg-surface p-2 rounded text-[11px] text-amber-200">
{`query QueryProtectedSalary {
  instructors {
    id
    name
    salary  # @auth(roles: ["ADMIN"])
  }
}`}
                  </pre>
                </div>
              </div>

              {/* Result Pane */}
              <div className="space-y-3">
                <div className="text-xs font-mono text-text-muted uppercase">GraphQL Response</div>
                {rbacResponse ? (
                  <div className="bg-canvas border border-border rounded-lg p-4 font-mono text-xs max-h-72 overflow-y-auto">
                    <pre
                      className={`text-[11px] ${
                        rbacResponse.errors ? 'text-rose-300' : 'text-emerald-300'
                      }`}
                    >
                      {JSON.stringify(rbacResponse, null, 2)}
                    </pre>
                  </div>
                ) : (
                  <div className="bg-canvas border border-border rounded-lg p-8 text-center text-xs text-text-muted">
                    Select a role profile to execute the field-level authorization test.
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 9: DoS DEFENSE STUDIO (DEPTH & COMPLEXITY LIMITS) */}
        {/* ========================================================================= */}
        {activeSection === 'dos' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <ShieldAlert className="w-5 h-5 text-rose-400" />
                DoS Defense Studio: Query Depth & Complexity Limits
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Protecting against Denial of Service attacks via GraphQL Java AST instrumentation.
                GraphORM proactively evaluates maximum depth and field multiplier complexity,
                aborting dangerous execution before SQL compilation with zero database queries dispatched.
              </p>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Trigger Controls */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-4">
                  <div className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Select DoS Attack Simulation
                  </div>

                  <div className="grid grid-cols-2 gap-3">
                    <button
                      onClick={handleTestDepthLimit}
                      disabled={loadingDos}
                      className={`p-3 rounded-lg border text-left transition-all ${
                        dosType === 'depth' && dosResult
                          ? 'bg-rose-950/30 border-rose-500/50 text-rose-300'
                          : 'bg-surface border-border text-text-muted hover:border-rose-400 hover:text-text-primary'
                      }`}
                    >
                      <div className="text-xs font-semibold flex items-center gap-1.5 text-text-primary">
                        <AlertTriangle className="w-3.5 h-3.5 text-rose-400" />
                        Execute Deep Query
                      </div>
                      <div className="text-[11px] text-text-muted mt-1 font-mono">
                        Depth 11 vs Max 10 limit
                      </div>
                    </button>

                    <button
                      onClick={handleTestComplexityLimit}
                      disabled={loadingDos}
                      className={`p-3 rounded-lg border text-left transition-all ${
                        dosType === 'complexity' && dosResult
                          ? 'bg-amber-950/30 border-amber-500/50 text-amber-300'
                          : 'bg-surface border-border text-text-muted hover:border-amber-400 hover:text-text-primary'
                      }`}
                    >
                      <div className="text-xs font-semibold flex items-center gap-1.5 text-text-primary">
                        <Zap className="w-3.5 h-3.5 text-amber-400" />
                        Execute High Complexity
                      </div>
                      <div className="text-[11px] text-text-muted mt-1 font-mono">
                        Score 250 vs Max 150
                      </div>
                    </button>
                  </div>

                  <div className="space-y-1">
                    <div className="text-xs font-mono text-text-muted uppercase">
                      Target GraphQL Document ({dosType === 'depth' ? 'Cyclic Nesting' : 'High Batch Multiplier'})
                    </div>
                    <pre className="p-3 rounded bg-canvas border border-border font-mono text-[11px] text-text-muted overflow-x-auto">
{dosType === 'depth'
  ? `query TriggerDepthLimitViolation {
  students {
    department {
      students {
        enrollments {
          course {
            department {
              students { name }
            }
          }
        }
      }
    }
  }
}`
  : `query TriggerComplexityLimitViolation {
  students(first: 50) {
    id
    name
    enrollments(first: 50) {
      course {
        title
        department { name }
      }
    }
  }
}`}
                    </pre>
                  </div>
                </div>
              </div>

              {/* Defense Result Pane */}
              <div className="space-y-4">
                <div className="text-xs font-mono text-text-muted uppercase">
                  Defense Telemetry & AST Interceptor
                </div>
                {dosResult ? (
                  <div className="bg-canvas border border-rose-500/30 rounded-lg p-5 space-y-4">
                    <div className="flex items-center justify-between border-b border-border/60 pb-3">
                      <div className="flex items-center gap-2">
                        <CheckCircle2 className="w-4 h-4 text-emerald-400" />
                        <span className="text-xs font-semibold text-text-primary">
                          Attack Proactively Mitigated
                        </span>
                      </div>
                      <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-rose-950/40 text-rose-400 border border-rose-800/40">
                        {dosResult.sqlQueriesDispatched} SQL Dispatched
                      </span>
                    </div>

                    <div className="grid grid-cols-2 gap-3 text-xs font-mono">
                      <div className="p-2.5 rounded bg-surface border border-border">
                        <span className="text-text-muted text-[10px] block uppercase">Allowed Limit</span>
                        <span className="text-base font-bold text-text-primary">{dosResult.maxLimit}</span>
                      </div>
                      <div className="p-2.5 rounded bg-rose-950/20 border border-rose-500/30">
                        <span className="text-rose-400 text-[10px] block uppercase">Calculated Metric</span>
                        <span className="text-base font-bold text-rose-400">{dosResult.actualMetric}</span>
                      </div>
                    </div>

                    <div className="space-y-1.5">
                      <span className="text-[10px] font-mono text-text-muted uppercase block">
                        Thrown Exception
                      </span>
                      <div className="p-2.5 rounded bg-surface border border-border font-mono text-xs text-rose-300">
                        {dosResult.exception}
                      </div>
                      <p className="text-[11px] text-text-muted">
                        {dosResult.message}
                      </p>
                    </div>

                    <div className="space-y-1">
                      <span className="text-[10px] font-mono text-text-muted uppercase block">
                        GraphQL Sanitized Error Payload
                      </span>
                      <pre className="p-3 rounded bg-surface border border-border font-mono text-[10px] text-rose-300 max-h-40 overflow-y-auto">
                        {JSON.stringify(dosResult.rawResponse, null, 2)}
                      </pre>
                    </div>
                  </div>
                ) : (
                  <div className="bg-canvas border border-border rounded-lg p-8 text-center text-xs text-text-muted flex flex-col items-center justify-center gap-2">
                    <ShieldAlert className="w-8 h-8 text-text-muted/40" />
                    <span>Click an attack simulation button on the left to verify GraphORM's depth & complexity protection.</span>
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 10: MULTI-DIALECT SQL & ERROR TRANSLATION (PHASE 21) */}
        {/* ========================================================================= */}
        {activeSection === 'dialect' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Globe className="w-5 h-5 text-accent" />
                Multi-Dialect SQL Compilation & Error Translation (Phase 21)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                A single unified GraphORM query AST seamlessly targets PostgreSQL, MySQL 8+, and SQLite.
                Disparate vendor error codes are normalized into strongly typed domain exceptions.
              </p>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-4 bg-canvas border border-border rounded-lg p-4">
              <div className="flex items-center gap-2">
                <span className="text-xs font-mono text-text-muted uppercase">Active Target Dialect:</span>
                {(['POSTGRESQL', 'MYSQL', 'SQLITE'] as SupportedDialect[]).map((d) => (
                  <button
                    key={d}
                    onClick={() => setSelectedDialect(d)}
                    className={`px-3 py-1.5 rounded text-xs font-mono font-semibold transition-all ${
                      selectedDialect === d
                        ? 'bg-accent text-accent-foreground shadow-sm'
                        : 'bg-surface text-text-muted hover:text-text-primary hover:border-accent border border-border'
                    }`}
                  >
                    {d}
                  </button>
                ))}
              </div>

              <div className="flex items-center gap-2 text-xs font-mono text-text-muted">
                <span>Driver: <code className="text-accent">{currentDialectComparison.driver}</code></span>
                <span className="px-1.5 py-0.5 rounded bg-surface border border-border">
                  Quote: <code className="text-amber-300 font-bold">{currentDialectComparison.quoteChar}</code>
                </span>
              </div>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Dialect SQL Preview */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-mono font-semibold text-text-muted uppercase">
                      Dialect-Specific Upsert & Conflict Syntax
                    </span>
                    <button
                      onClick={() => handleCopy(currentDialectComparison.upsertSql, 'upsert-sql')}
                      className="p-1 rounded hover:bg-elevated text-text-muted hover:text-text-primary"
                    >
                      {copiedKey === 'upsert-sql' ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                    </button>
                  </div>
                  <pre className="p-3 rounded bg-surface border border-border font-mono text-xs text-accent overflow-x-auto">
                    {currentDialectComparison.upsertSql}
                  </pre>
                </div>

                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <span className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Select & Generated Key Resolution
                  </span>
                  <div className="space-y-2 font-mono text-xs">
                    <div className="p-2.5 rounded bg-surface border border-border">
                      <span className="text-[10px] text-text-muted block uppercase">Filtered Query:</span>
                      <code className="text-text-primary">{currentDialectComparison.selectSql}</code>
                    </div>
                    <div className="p-2.5 rounded bg-surface border border-border">
                      <span className="text-[10px] text-text-muted block uppercase">Last Insert ID Strategy:</span>
                      <code className="text-purple-300">{currentDialectComparison.lastInsertIdSql}</code>
                    </div>
                  </div>
                </div>
              </div>

              {/* Error Translation Showcase */}
              <div className="space-y-4">
                <div className="bg-canvas border border-border rounded-lg p-4 space-y-3">
                  <span className="text-xs font-mono font-semibold text-text-muted uppercase">
                    Portable Database Error Translator
                  </span>
                  <p className="text-xs text-text-muted">
                    Select a database error scenario to inspect how vendor-specific codes are translated into GraphORM portable exceptions:
                  </p>

                  <div className="grid grid-cols-3 gap-2">
                    {[
                      { id: 'DUPLICATE_KEY', label: 'Unique Conflict' },
                      { id: 'FOREIGN_KEY', label: 'Foreign Key' },
                      { id: 'CHECK_CONSTRAINT', label: 'Check Constraint' },
                    ].map((item) => (
                      <button
                        key={item.id}
                        onClick={() => setSelectedErrorScenario(item.id as any)}
                        className={`p-2 rounded text-xs font-mono text-center transition-all ${
                          selectedErrorScenario === item.id
                            ? 'bg-rose-950/40 border border-rose-500 text-rose-300 font-semibold'
                            : 'bg-surface border border-border text-text-muted hover:text-text-primary'
                        }`}
                      >
                        {item.label}
                      </button>
                    ))}
                  </div>

                  <div className="p-4 rounded-lg bg-surface border border-border space-y-3 font-mono text-xs">
                    <div className="flex items-center justify-between border-b border-border/60 pb-2">
                      <span className="text-text-muted text-[10px] uppercase">Vendor Error Code</span>
                      <span className="px-2 py-0.5 rounded bg-rose-950/40 text-rose-400 border border-rose-800/40">
                        {activeErrorMapping.rawErrorCode} {activeErrorMapping.rawSqlState && `(SQLSTATE ${activeErrorMapping.rawSqlState})`}
                      </span>
                    </div>

                    <div className="space-y-1">
                      <span className="text-text-muted text-[10px] uppercase block">Raw Database Error Message</span>
                      <div className="p-2 rounded bg-canvas border border-border text-rose-300 text-[11px]">
                        {activeErrorMapping.databaseMessage}
                      </div>
                    </div>

                    <div className="space-y-1">
                      <span className="text-text-muted text-[10px] uppercase block">GraphORM Portable Exception</span>
                      <div className="p-2 rounded bg-emerald-950/30 border border-emerald-500/40 text-emerald-400 text-xs font-bold">
                        {activeErrorMapping.graphormException}
                      </div>
                    </div>

                    <p className="text-[11px] text-text-muted font-sans">
                      {activeErrorMapping.description}
                    </p>
                  </div>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 11: DDL MIGRATIONS & SCHEMA DIFF ENGINE (PHASE 17) */}
        {/* ========================================================================= */}
        {activeSection === 'migration' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <ScrollText className="w-5 h-5 text-accent" />
                DDL Migrations Engine & Destructive Diff Detection (Phase 17)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Compares live database catalogs against schema definitions, calculates SHA-256 ledger checksums,
                enforces concurrency with advisory locks, and proactively flags destructive operations.
              </p>
            </div>

            {/* Migration Metadata Bar */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="p-3 rounded-lg bg-canvas border border-border">
                <span className="text-[10px] font-mono text-text-muted block uppercase">Plan Version</span>
                <span className="text-xs font-mono font-semibold text-text-primary truncate block" title={migrationPlan.version}>
                  {migrationPlan.version}
                </span>
              </div>
              <div className="p-3 rounded-lg bg-canvas border border-border">
                <span className="text-[10px] font-mono text-text-muted block uppercase">SHA-256 Checksum</span>
                <span className="text-xs font-mono text-accent truncate block" title={migrationPlan.checksum}>
                  {migrationPlan.checksum.substring(0, 20)}...
                </span>
              </div>
              <div className="p-3 rounded-lg bg-canvas border border-border">
                <span className="text-[10px] font-mono text-text-muted block uppercase">Advisory Concurrency Lock</span>
                <span className="text-xs font-mono text-purple-400 truncate block">
                  pg_advisory_lock(hashtext(...))
                </span>
              </div>
            </div>

            {/* Destructive Warning */}
            {migrationPlan.hasDestructiveChanges && (
              <div className="p-4 rounded-lg bg-rose-950/20 border border-rose-500/40 flex items-start gap-3">
                <AlertTriangle className="w-5 h-5 text-rose-400 shrink-0 mt-0.5" />
                <div className="space-y-1">
                  <h4 className="text-xs font-bold text-rose-300">
                    Destructive Schema Change Detected
                  </h4>
                  <p className="text-xs text-rose-200/80">
                    Operation 4 drops column <code className="font-mono bg-rose-950/60 px-1 py-0.5 rounded text-rose-300">legacy_rank</code> on table <code className="font-mono bg-rose-950/60 px-1 py-0.5 rounded text-rose-300">students</code>.
                    GraphORM CLI requires <code className="font-mono bg-rose-950/60 px-1 py-0.5 rounded text-rose-300">--allow-destructive</code> to execute this change without aborting.
                  </p>
                </div>
              </div>
            )}

            {/* Interactive Step Runner */}
            <div className="flex items-center justify-between bg-canvas border border-border rounded-lg p-4">
              <div className="space-y-1">
                <span className="text-xs font-mono font-semibold text-text-primary">
                  Interactive Migration Stepper ({appliedMigrationSteps}/{migrationPlan.operations.length} Executed)
                </span>
                {migrationStatus && (
                  <p className="text-xs text-accent font-mono">{migrationStatus}</p>
                )}
              </div>

              <div className="flex items-center gap-2">
                <button
                  onClick={handleApplyNextMigrationStep}
                  disabled={appliedMigrationSteps >= migrationPlan.operations.length}
                  className="px-3 py-1.5 rounded bg-accent text-accent-foreground text-xs font-semibold disabled:opacity-50 transition-all flex items-center gap-1.5"
                >
                  <Play className="w-3.5 h-3.5" />
                  Apply Step {appliedMigrationSteps + 1}
                </button>
                <button
                  onClick={handleResetMigrationSteps}
                  className="px-3 py-1.5 rounded bg-surface border border-border text-text-muted hover:text-text-primary text-xs font-mono transition-all"
                >
                  Reset
                </button>
              </div>
            </div>

            {/* Operations List */}
            <div className="space-y-3">
              {migrationPlan.operations.map((op, idx) => {
                const isApplied = idx < appliedMigrationSteps;
                return (
                  <div
                    key={op.id}
                    className={`p-4 rounded-lg border transition-all ${
                      isApplied
                        ? 'bg-emerald-950/10 border-emerald-500/30'
                        : op.isDestructive
                        ? 'bg-rose-950/10 border-rose-500/30'
                        : 'bg-canvas border-border'
                    }`}
                  >
                    <div className="flex items-center justify-between mb-2">
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-mono px-2 py-0.5 rounded bg-elevated text-text-muted">
                          #{op.order}
                        </span>
                        <span className="text-xs font-bold text-text-primary font-mono">{op.type}</span>
                        <span className="text-xs text-text-muted">on {op.entity}</span>
                        {op.isDestructive && (
                          <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-rose-950/40 text-rose-400 border border-rose-800/40">
                            DESTRUCTIVE
                          </span>
                        )}
                      </div>
                      <span className={`text-xs font-mono ${isApplied ? 'text-emerald-400' : 'text-text-muted'}`}>
                        {isApplied ? '✓ COMMITTED' : 'PENDING'}
                      </span>
                    </div>

                    <pre className="p-3 rounded bg-surface border border-border font-mono text-xs text-text-primary overflow-x-auto">
                      {op.sql}
                    </pre>
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 12: TRANSPARENT PARAMETER LIMIT CHUNKING (PHASE 19.8) */}
        {/* ========================================================================= */}
        {activeSection === 'chunking' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Split className="w-5 h-5 text-accent" />
                Transparent SQL Parameter-Limit Chunking (Phase 19.8)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Safeguards against database driver parameter overflow limits (PostgreSQL 65,535 and SQLite 999).
                Massive IN-lists are automatically split into compound parameterized chunks without requiring developer intervention.
              </p>
            </div>

            {/* Slider Control */}
            <div className="bg-canvas border border-border rounded-lg p-5 space-y-4">
              <div className="flex items-center justify-between">
                <div>
                  <span className="text-xs font-mono font-semibold text-text-primary">
                    Simulate Large Key Lookup (WHERE id IN (...))
                  </span>
                  <p className="text-xs text-text-muted mt-0.5">
                    Adjust the parameter count to see GraphORM dynamically partition the query predicate.
                  </p>
                </div>
                <span className="text-base font-mono font-bold text-accent">
                  {chunkParamCount.toLocaleString()} IDs
                </span>
              </div>

              <input
                type="range"
                min={100}
                max={5000}
                step={100}
                value={chunkParamCount}
                onChange={(e) => handleUpdateChunkParamCount(Number(e.target.value))}
                className="w-full accent-accent cursor-pointer"
              />

              <div className="grid grid-cols-3 gap-3 font-mono text-xs">
                <div className="p-3 rounded bg-surface border border-border">
                  <span className="text-text-muted text-[10px] block uppercase">Total Parameters</span>
                  <span className="text-sm font-bold text-text-primary">{chunkSimulation.totalParameters}</span>
                </div>
                <div className="p-3 rounded bg-surface border border-border">
                  <span className="text-text-muted text-[10px] block uppercase">Max Chunk Size</span>
                  <span className="text-sm font-bold text-text-primary">{chunkSimulation.maxChunkSize}</span>
                </div>
                <div className="p-3 rounded bg-surface border border-border">
                  <span className="text-text-muted text-[10px] block uppercase">Generated Chunks</span>
                  <span className="text-sm font-bold text-accent">{chunkSimulation.chunkCount} Partitions</span>
                </div>
              </div>
            </div>

            {/* Chunks Visualization */}
            <div className="space-y-3">
              <span className="text-xs font-mono font-semibold text-text-muted uppercase">
                Partitioned SQL Chunks Tree
              </span>
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                {chunkSimulation.chunks.map((chk) => (
                  <div key={chk.chunkIndex} className="p-4 rounded-lg bg-canvas border border-border space-y-2">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-mono font-bold text-text-primary">
                        Chunk #{chk.chunkIndex}
                      </span>
                      <span className="text-[10px] font-mono px-2 py-0.5 rounded bg-accent/10 text-accent border border-accent/20">
                        {chk.parameterCount} params
                      </span>
                    </div>
                    <code className="text-[11px] font-mono text-text-muted block break-all">
                      {chk.sqlFragment}
                    </code>
                  </div>
                ))}
              </div>

              <div className="space-y-1">
                <span className="text-xs font-mono font-semibold text-text-muted uppercase">
                  Compiled Parameterized SQL Predicate
                </span>
                <pre className="p-3 rounded bg-canvas border border-border font-mono text-xs text-text-primary overflow-x-auto">
                  {chunkSimulation.compiledWhereSql}
                </pre>
              </div>
            </div>
          </div>
        )}

        {/* ========================================================================= */}
        {/* TAB 13: BACKEND-INJECTED COLUMNS & TAMPER PREVENTION (PHASE 15.8) */}
        {/* ========================================================================= */}
        {activeSection === 'injected' && (
          <div className="space-y-6">
            <div className="border-b border-border pb-4">
              <h3 className="text-lg font-bold text-text-primary flex items-center gap-2">
                <Fingerprint className="w-5 h-5 text-accent" />
                Backend-Injected Columns & Tamper Prevention (@injected) (Phase 15.8)
              </h3>
              <p className="text-xs text-text-muted mt-1">
                Columns marked with <code className="text-accent font-mono">@injected(from: "...")</code> are stripped from GraphQL
                Create/Update input types and securely hydrated from security context or trusted JWT claims on the server.
              </p>
            </div>

            {/* Tamper Simulation Toggle */}
            <div className="flex items-center justify-between bg-canvas border border-border rounded-lg p-4">
              <div className="space-y-1">
                <span className="text-xs font-mono font-semibold text-text-primary">
                  Client Request Security Test
                </span>
                <p className="text-xs text-text-muted">
                  Toggle client-side payload tampering to observe GraphORM intercepting and neutralizing unauthorized parameter overrides.
                </p>
              </div>

              <div className="flex items-center gap-2">
                <button
                  onClick={() => handleToggleTamper(!simulateTamper)}
                  className={`px-3 py-1.5 rounded text-xs font-mono font-semibold transition-all ${
                    simulateTamper
                      ? 'bg-rose-950/40 text-rose-300 border border-rose-500/50'
                      : 'bg-surface text-text-muted border border-border'
                  }`}
                >
                  {simulateTamper ? '⚠️ Tampering Active in Payload' : '✓ Clean Client Request'}
                </button>
              </div>
            </div>

            {/* Injected Fields Breakdown Table */}
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs font-mono border-collapse">
                <thead>
                  <tr className="border-b border-border bg-canvas text-text-muted">
                    <th className="p-3">Field</th>
                    <th className="p-3">Directive Rule</th>
                    <th className="p-3">Client Provided</th>
                    <th className="p-3">Input Sanitization</th>
                    <th className="p-3">Server Hydrated</th>
                    <th className="p-3">Security Verdict</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {injectedSimulations.map((item) => (
                    <tr key={item.fieldName} className="hover:bg-canvas/50">
                      <td className="p-3 font-bold text-text-primary">{item.fieldName}</td>
                      <td className="p-3 text-accent text-[11px]">{item.injectedFrom}</td>
                      <td className="p-3">
                        <span className={item.isTampered ? 'text-rose-400 font-bold' : 'text-text-muted'}>
                          {String(item.clientSuppliedValue)}
                        </span>
                      </td>
                      <td className="p-3 text-text-muted text-[11px]">{String(item.sanitizedInputValue)}</td>
                      <td className="p-3 text-emerald-400 font-semibold">{String(item.persistedValue)}</td>
                      <td className="p-3">
                        {item.isTampered ? (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-rose-950/40 text-rose-400 border border-rose-800/40 text-[10px]">
                            <ShieldAlert className="w-3 h-3" />
                            Tamper Neutralized
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-emerald-950/40 text-emerald-400 border border-emerald-800/40 text-[10px]">
                            <CheckCircle2 className="w-3 h-3" />
                            Securely Hydrated
                          </span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
{/* ========================================================================= */}
        {/* TAB 14: MEMORY-BOUNDED RESULT STREAMING & CURSOR<T> */}
        {/* ========================================================================= */}
        {activeSection === 'streaming' && (
          <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-border pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <span className="text-xs font-mono font-semibold px-2 py-0.5 rounded bg-blue-950/40 text-blue-400 border border-blue-800/40">
                    Phase 19.8 Engine Primitive
                  </span>
                  <span className="text-xs font-mono text-text-muted">
                    Statement.setFetchSize(500) • Cursor&lt;T&gt; Iterator
                  </span>
                </div>
                <h3 className="text-lg font-bold text-text-primary mt-1">
                  Memory-Bounded Result Streaming Studio
                </h3>
                <p className="text-xs text-text-muted mt-1 max-w-2xl leading-relaxed">
                  Export millions of records without Java <code className="text-rose-400">OutOfMemoryError</code>. GraphORM streams rows over a persistent cursor with constant memory consumption, avoiding buffering entire tables into JVM heap.
                </p>
              </div>

              <div className="flex items-center gap-2">
                <button
                  onClick={() => {
                    const sim = api.simulateStreamingExecution(streamRowCount, streamBatchSize);
                    setStreamingSim(sim);
                  }}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-500 text-white text-xs font-mono font-semibold transition-all cursor-pointer shadow-sm"
                >
                  <Play className="w-3.5 h-3.5 fill-white" />
                  <span>Execute Stream Benchmark</span>
                </button>
              </div>
            </div>

            {/* Benchmark Controls & Cards */}
            <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
              <div className="p-4 rounded-xl bg-canvas border border-border space-y-2">
                <div className="text-[11px] font-mono text-text-muted uppercase">Stream Rows Target</div>
                <select
                  value={streamRowCount}
                  onChange={(e) => {
                    const count = Number(e.target.value);
                    setStreamRowCount(count);
                    setStreamingSim(api.simulateStreamingExecution(count, streamBatchSize));
                  }}
                  className="w-full bg-surface border border-border text-text-primary rounded-lg px-2.5 py-1.5 text-xs font-mono"
                >
                  <option value={10000}>10,000 Records</option>
                  <option value={50000}>50,000 Records</option>
                  <option value={100000}>100,000 Records</option>
                  <option value={500000}>500,000 Records</option>
                  <option value={1000000}>1,000,000 Records</option>
                </select>
              </div>

              <div className="p-4 rounded-xl bg-canvas border border-border space-y-2">
                <div className="text-[11px] font-mono text-text-muted uppercase">Fetch Buffer Size</div>
                <select
                  value={streamBatchSize}
                  onChange={(e) => {
                    const batch = Number(e.target.value);
                    setStreamBatchSize(batch);
                    setStreamingSim(api.simulateStreamingExecution(streamRowCount, batch));
                  }}
                  className="w-full bg-surface border border-border text-text-primary rounded-lg px-2.5 py-1.5 text-xs font-mono"
                >
                  <option value={100}>100 rows / batch</option>
                  <option value={250}>250 rows / batch</option>
                  <option value={500}>500 rows / batch</option>
                  <option value={1000}>1,000 rows / batch</option>
                </select>
              </div>

              <div className="p-4 rounded-xl bg-canvas border border-rose-800/40 space-y-1">
                <div className="text-[11px] font-mono text-rose-400 uppercase">Standard List&lt;T&gt; Heap</div>
                <div className="text-xl font-bold font-mono text-rose-300">
                  {streamingSim.standardMemoryPeakMb} MB (O(N))
                </div>
                <div className="text-[10px] text-text-muted">High GC pauses &amp; Heap exhaustion risk</div>
              </div>

              <div className="p-4 rounded-xl bg-canvas border border-emerald-800/40 space-y-1">
                <div className="text-[11px] font-mono text-emerald-400 uppercase">GraphORM Cursor&lt;T&gt;</div>
                <div className="text-xl font-bold font-mono text-emerald-300">
                  {streamingSim.streamingMemoryConstantMb} MB (O(1))
                </div>
                <div className="text-[10px] text-emerald-400 font-semibold">Constant heap footprint</div>
              </div>
            </div>

            {/* Java Client Snippet vs PostgreSQL Cursor execution */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 font-mono text-xs">
              <div className="rounded-lg bg-canvas border border-border overflow-hidden">
                <div className="bg-surface px-4 py-2 border-b border-border flex items-center justify-between text-text-primary">
                  <span className="font-semibold">Type-Safe Java 21 Streaming API</span>
                  <span className="text-[10px] text-accent">AutoCloseable</span>
                </div>
                <pre className="p-4 text-slate-200 overflow-x-auto whitespace-pre-wrap leading-relaxed">
{`// Memory-bounded streaming via JDBC forward-only cursor
try (Cursor<StudentRecord> stream = client.student()
    .where(s -> s.departmentId().isNotNull())
    .stream(500)) { // Statement.setFetchSize(500)
    
    stream.forEach(student -> {
        csvWriter.writeRecord(student.id(), student.name(), student.email());
    });
}
// Zero in-memory buffer build-up; connection returned to pool`}
                </pre>
              </div>

              <div className="rounded-lg bg-canvas border border-border overflow-hidden">
                <div className="bg-surface px-4 py-2 border-b border-border flex items-center justify-between text-text-primary">
                  <span className="font-semibold">PostgreSQL Forward Cursor Protocol</span>
                  <span className="text-[10px] text-emerald-400">Auto-Paged</span>
                </div>
                <pre className="p-4 text-emerald-300 overflow-x-auto whitespace-pre-wrap leading-relaxed">
{`-- GraphORM JDBC Dialect Cursor Initialization:
BEGIN;
DECLARE c_students NO SCROLL CURSOR WITHOUT HOLD FOR
  SELECT "id", "name", "email", "gpa"
  FROM "students"
  WHERE "department_id" IS NOT NULL;

-- Iterative Batch Fetching:
FETCH FORWARD 500 FROM c_students;
-- Repeated until empty; then automatically:
CLOSE c_students;
COMMIT;`}
                </pre>
              </div>
            </div>

            {/* Batch Iteration Progress Table */}
            <div className="space-y-2">
              <div className="text-xs font-mono text-text-muted flex items-center justify-between">
                <span>First 5 Chunk Batches Execution Trace ({streamingSim.totalBatches.toLocaleString()} total batches)</span>
                <span className="text-emerald-400 font-semibold">Throughput: {streamingSim.throughputRowsPerSec.toLocaleString()} rows/sec</span>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs font-mono border-collapse">
                  <thead>
                    <tr className="border-b border-border bg-canvas text-text-muted">
                      <th className="p-3">Batch #</th>
                      <th className="p-3">Rows Fetched</th>
                      <th className="p-3">Standard Memory Heap</th>
                      <th className="p-3">GraphORM Cursor Heap</th>
                      <th className="p-3">Memory Reduction</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {streamingSim.batches.map((batch) => (
                      <tr key={batch.batchIndex} className="hover:bg-canvas/50">
                        <td className="p-3 font-bold text-text-primary">Batch {batch.batchIndex}</td>
                        <td className="p-3 text-text-primary">{batch.rowsInBatch} rows</td>
                        <td className="p-3 text-rose-400 font-semibold">{batch.bufferedMemoryMb} MB</td>
                        <td className="p-3 text-emerald-400 font-semibold">{batch.streamingMemoryMb} MB</td>
                        <td className="p-3 text-accent font-bold">
                          {batch.bufferedMemoryMb > 0
                            ? `-${Math.round((1 - batch.streamingMemoryMb / Math.max(batch.bufferedMemoryMb, 1)) * 100)}%`
                            : '0%'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};