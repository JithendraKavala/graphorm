import "@testing-library/jest-dom/vitest";
import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { ViewModelsDeepDive } from '../ViewModelsDeepDive';

describe('ViewModelsDeepDive Component', () => {
  it('renders section title and default Virtual Views strategy', () => {
    render(<ViewModelsDeepDive />);
    expect(screen.getByText('Schema-Defined View Models')).toBeInTheDocument();
    expect(screen.getByText('Strategy B: Virtual Views (Joined AST)')).toBeInTheDocument();
    expect(screen.getByText('view StudentDashboard (Virtual View Model)')).toBeInTheDocument();
    expect(screen.getByText(/@@from\(Student, as: "s"\)/i)).toBeInTheDocument();
  });

  it('switches to Physical Views strategy A', () => {
    render(<ViewModelsDeepDive />);
    const physicalBtn = screen.getByRole('button', { name: /Strategy A: Physical Views/i });
    fireEvent.click(physicalBtn);

    expect(screen.getByText('view DepartmentStats (Database-Backed View)')).toBeInTheDocument();
    expect(screen.getByText(/@@map\("v_department_stats"\)/i)).toBeInTheDocument();
  });

  it('switches to Raw SQL Subquery Views strategy C', () => {
    render(<ViewModelsDeepDive />);
    const rawQueryBtn = screen.getByRole('button', { name: /Strategy C: Raw SQL Subquery Views/i });
    fireEvent.click(rawQueryBtn);

    expect(screen.getByText('view DepartmentGpaRank (Subquery & CTE View)')).toBeInTheDocument();
    expect(screen.getByText(/WITH RankedStudents AS/i)).toBeInTheDocument();
    expect(screen.getByText(/DENSE_RANK\(\) OVER/i)).toBeInTheDocument();
  });
});
