import '@testing-library/jest-dom/vitest';
import React from 'react';
import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { ProtectedField } from '../ProtectedField';
import { AcademicRole } from '../../../types/graphorm';

describe('ProtectedField Component', () => {
  const adminRole: AcademicRole = 'ADMIN';
  const instructorRole: AcademicRole = 'INSTRUCTOR';
  const studentRole: AcademicRole = 'STUDENT';
  const guestRole: AcademicRole = 'GUEST';

  it('renders authorized value with AUTH badge when role matches ADMIN', () => {
    render(
      <ProtectedField
        currentRole={adminRole}
        requiredRoles={['ADMIN']}
        value={<span data-testid="salary-val">$125,000</span>}
        showBadge={true}
      />
    );

    expect(screen.getByTestId('salary-val')).toBeInTheDocument();
    expect(screen.getByText('$125,000')).toBeInTheDocument();
    expect(screen.getByText('AUTH')).toBeInTheDocument();
  });

  it('renders authorized value without badge when showBadge is false', () => {
    render(
      <ProtectedField
        currentRole={instructorRole}
        requiredRoles={['ADMIN', 'INSTRUCTOR']}
        value={<span>Grade: A</span>}
        showBadge={false}
      />
    );

    expect(screen.getByText('Grade: A')).toBeInTheDocument();
    expect(screen.queryByText('AUTH')).not.toBeInTheDocument();
  });

  it('renders restricted placeholder with lock icon and @auth badge when role is STUDENT and requires ADMIN', () => {
    render(
      <ProtectedField
        currentRole={studentRole}
        requiredRoles={['ADMIN']}
        value={<span>$125,000</span>}
        fallbackText="Confidential Salary"
      />
    );

    expect(screen.queryByText('$125,000')).not.toBeInTheDocument();
    expect(screen.getByText('Confidential Salary')).toBeInTheDocument();
    expect(screen.getByText('@auth')).toBeInTheDocument();
  });

  it('renders restricted placeholder when role is GUEST', () => {
    render(
      <ProtectedField
        currentRole={guestRole}
        requiredRoles={['ADMIN', 'INSTRUCTOR']}
        value={<span>Confidential GPA</span>}
      />
    );

    expect(screen.queryByText('Confidential GPA')).not.toBeInTheDocument();
    expect(screen.getByText('Restricted')).toBeInTheDocument();
    expect(screen.getByText('@auth')).toBeInTheDocument();
  });

  it('includes helpful tooltip with required roles in title attribute', () => {
    const { container } = render(
      <ProtectedField
        currentRole={studentRole}
        requiredRoles={['ADMIN', 'INSTRUCTOR']}
        value={<span>Secret Data</span>}
      />
    );

    const restrictedElement = container.querySelector('[title]');
    expect(restrictedElement).toBeInTheDocument();
    expect(restrictedElement?.getAttribute('title')).toContain('requires ADMIN or INSTRUCTOR privilege (@auth)');
  });
});
