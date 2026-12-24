import "@testing-library/jest-dom/vitest";
import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { LiveFeatureShowcase } from '../LiveFeatureShowcase';

describe('LiveFeatureShowcase Component', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('Network offline')));
  });

  it('renders header banner and feature tabs correctly', () => {
    render(<LiveFeatureShowcase />);
    expect(screen.getByText('GraphORM Interactive Feature Lab')).toBeInTheDocument();
    expect(screen.getByText('Relay Keyset Cursor Pagination')).toBeInTheDocument();
    expect(screen.getByText('@version Locking')).toBeInTheDocument();
    expect(screen.getByText('Idempotent Upsert')).toBeInTheDocument();
  });

  it('switches between feature tabs interactively', () => {
    render(<LiveFeatureShowcase />);
    
    // Switch to @version Locking
    const versionTab = screen.getByText('@version Locking');
    fireEvent.click(versionTab);
    expect(screen.getByText('@version Optimistic Concurrency Control')).toBeInTheDocument();
    expect(screen.getByText(/WHERE id = \? AND version = \?/i)).toBeInTheDocument();

    // Switch to Idempotent Upsert
    const upsertTab = screen.getByText('Idempotent Upsert');
    fireEvent.click(upsertTab);
    expect(screen.getByText('Idempotent Upsert Operations')).toBeInTheDocument();
    expect(screen.getAllByText(/ON CONFLICT \("email"\) DO UPDATE SET/i).length).toBeGreaterThanOrEqual(1);

    // Switch to Batch Insert
    const batchTab = screen.getByText('Batch Insert');
    fireEvent.click(batchTab);
    expect(screen.getByText('Atomic Multi-Row Batch Operations')).toBeInTheDocument();

    // Switch to Realtime CDC
    const realtimeTab = screen.getByText('CDC & @@notify');
    fireEvent.click(realtimeTab);
    expect(screen.getByText('Change Data Capture (@@notify & SSE)')).toBeInTheDocument();

    // Switch to Multi-Tenant
    const tenantTab = screen.getByText('Multi-Tenant');
    fireEvent.click(tenantTab);
    expect(screen.getByText('Multi-Tenant Partition Isolation (@tenantId)')).toBeInTheDocument();

    // Switch to L2 Cache
    const cacheTab = screen.getByText('L2 @cached');
    fireEvent.click(cacheTab);
    expect(screen.getByText('L2 @cached View Models & Mutation Eviction')).toBeInTheDocument();

    // Switch to RBAC
    const rbacTab = screen.getByText('Security @auth');
    fireEvent.click(rbacTab);
    expect(screen.getByText('Declarative Field-Level Security (@auth)')).toBeInTheDocument();
  });

  it('triggers upsert execution without error', async () => {
    render(<LiveFeatureShowcase />);
    const upsertTab = screen.getByText('Idempotent Upsert');
    fireEvent.click(upsertTab);

    const executeBtn = screen.getByText(/Execute Idempotent Upsert/i);
    expect(executeBtn).toBeInTheDocument();
    fireEvent.click(executeBtn);

    // Record should be displayed after execution
    const successBadge = await screen.findByText(/Upsert Succeeded/i);
    expect(successBadge).toBeInTheDocument();
  });

  it('triggers optimistic locking conflict and displays HTTP 409 OptimisticLockException', async () => {
    render(<LiveFeatureShowcase />);
    const versionTab = screen.getByText('@version Locking');
    fireEvent.click(versionTab);

    const conflictBtn = await screen.findByText(/Trigger Conflict/i);
    expect(conflictBtn).toBeInTheDocument();
    fireEvent.click(conflictBtn);

    const conflictHeader = await screen.findByText(/HTTP 409 Conflict — OptimisticLockException/i);
    expect(conflictHeader).toBeInTheDocument();
  });

  it('triggers DoS query depth limit defense and displays GraphOrmDepthExceededException mitigation', async () => {
    render(<LiveFeatureShowcase />);
    const dosTab = screen.getByText('DoS Defense');
    fireEvent.click(dosTab);

    const deepBtn = screen.getByText(/Execute Deep Query/i);
    expect(deepBtn).toBeInTheDocument();
    fireEvent.click(deepBtn);

    const mitigationBanner = await screen.findByText(/Attack Proactively Mitigated/i);
    expect(mitigationBanner).toBeInTheDocument();
    expect(
      screen.getByText('com.graphorm.graphql.security.GraphOrmDepthExceededException')
    ).toBeInTheDocument();
    expect(screen.getByText(/0 SQL Dispatched/i)).toBeInTheDocument();
  });

  it('triggers DoS query complexity defense and displays GraphOrmComplexityExceededException mitigation', async () => {
    render(<LiveFeatureShowcase />);
    const dosTab = screen.getByText('DoS Defense');
    fireEvent.click(dosTab);

    const complexityBtn = screen.getByText(/Execute High Complexity/i);
    expect(complexityBtn).toBeInTheDocument();
    fireEvent.click(complexityBtn);

    const mitigationBanner = await screen.findByText(/Attack Proactively Mitigated/i);
    expect(mitigationBanner).toBeInTheDocument();
    expect(
      screen.getByText('com.graphorm.graphql.security.GraphOrmComplexityExceededException')
    ).toBeInTheDocument();
    expect(screen.getByText(/Score 250 vs Max 150/i)).toBeInTheDocument();
  });

  it('renders Multi-Dialect tab and switches between PostgreSQL, MySQL, and SQLite drivers', () => {
    render(<LiveFeatureShowcase />);
    const dialectTab = screen.getByText('Multi-Dialect');
    fireEvent.click(dialectTab);

    expect(screen.getByText('org.postgresql.Driver')).toBeInTheDocument();

    const mysqlBtn = screen.getByRole('button', { name: 'MYSQL' });
    fireEvent.click(mysqlBtn);
    expect(screen.getByText('com.mysql.cj.jdbc.Driver')).toBeInTheDocument();

    const sqliteBtn = screen.getByRole('button', { name: 'SQLITE' });
    fireEvent.click(sqliteBtn);
    expect(screen.getByText('org.sqlite.JDBC')).toBeInTheDocument();
  });

  it('renders DDL Migrations tab and executes migration stepper', () => {
    render(<LiveFeatureShowcase />);
    const migrationTab = screen.getByText('DDL Migrations');
    fireEvent.click(migrationTab);

    expect(screen.getByText(/Destructive Schema Change Detected/i)).toBeInTheDocument();
    expect(screen.getByText(/0\/4 Executed/i)).toBeInTheDocument();

    const stepBtn = screen.getByRole('button', { name: /Apply Step 1/i });
    fireEvent.click(stepBtn);
    expect(screen.getByText(/Executed step 1\/4/i)).toBeInTheDocument();
  });

  it('renders Limit Chunking tab and visualizes partitioned parameter chunks', () => {
    render(<LiveFeatureShowcase />);
    const chunkingTab = screen.getByText('Limit Chunking');
    fireEvent.click(chunkingTab);

    expect(screen.getByText('2,500 IDs')).toBeInTheDocument();
    expect(screen.getByText('3 Partitions')).toBeInTheDocument();
    expect(screen.getByText('Chunk #1')).toBeInTheDocument();
  });

  it('renders Injected Columns tab and toggles client tamper simulation', () => {
    render(<LiveFeatureShowcase />);
    const injectedTab = screen.getByText('Injected Columns');
    fireEvent.click(injectedTab);

    expect(screen.getAllByText(/Tamper Neutralized/i).length).toBeGreaterThanOrEqual(1);

    const toggleBtn = screen.getByRole('button', { name: /Tampering Active in Payload/i });
    fireEvent.click(toggleBtn);
    expect(screen.getAllByText(/Securely Hydrated/i).length).toBeGreaterThanOrEqual(1);
  });

  it('renders Cursor<T> Streaming tab and benchmarks memory reduction', () => {
    render(<LiveFeatureShowcase />);
    const streamingTab = screen.getByText('Cursor<T> Streaming');
    fireEvent.click(streamingTab);

    expect(screen.getByText('Memory-Bounded Result Streaming Studio')).toBeInTheDocument();
    expect(screen.getByText('512 MB (O(N))')).toBeInTheDocument();
    expect(screen.getByText('12 MB (O(1))')).toBeInTheDocument();
    expect(screen.getByText('Execute Stream Benchmark')).toBeInTheDocument();
    expect(screen.getByText(/Batch 1/i)).toBeInTheDocument();
  });
});
