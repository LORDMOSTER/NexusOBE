import React, { useState, useContext, useEffect, useMemo } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import { useToast } from './Notifications';
import FacultyDashboard from '../pages/faculty/FacultyDashboard';
import ExamWizard from '../pages/faculty/ExamWizard';
import MyCourses from '../pages/faculty/MyCourses';
import PaperRequestsPage from '../pages/faculty/PaperRequestsPage';
import QuestionBankPage from '../pages/faculty/QuestionBankPage';
import ApprovalsQueuePage from '../pages/faculty/ApprovalsQueuePage';
import AttainmentPage from '../pages/faculty/AttainmentPage';
import CourseFilePage from '../pages/faculty/CourseFilePage';
import FigureLibraryPage from '../pages/faculty/FigureLibraryPage';
import CourseBuilder from '../pages/CourseBuilder';
import ActivityTimelinePage from '../pages/ActivityTimelinePage';
import VaultAccessLogPage from '../pages/VaultAccessLogPage';
import PageHeader from './PageHeader';
import TopNavShell from './TopNavShell';
import StatePanel from './StatePanel';

const Icon = ({ type, size = 16 }) => {
  const s = { width: size, height: size, display: 'block', flexShrink: 0 };
  const p = { fill: 'none', stroke: 'currentColor', strokeWidth: 1.75, strokeLinecap: 'round', strokeLinejoin: 'round' };
  switch (type) {
    case 'dashboard':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="3" width="7" height="7" {...p}/><rect x="14" y="3" width="7" height="7" {...p}/><rect x="3" y="14" width="7" height="7" {...p}/><rect x="14" y="14" width="7" height="7" {...p}/></svg>;
    case 'questions':
      return <svg {...s} viewBox="0 0 24 24"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" {...p}/><polyline points="14 2 14 8 20 8" {...p}/><line x1="9" y1="13" x2="15" y2="13" {...p}/><line x1="9" y1="17" x2="13" y2="17" {...p}/></svg>;
    case 'generate':
      return <svg {...s} viewBox="0 0 24 24"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2" {...p}/></svg>;
    case 'courses':
      return <svg {...s} viewBox="0 0 24 24"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" {...p}/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z" {...p}/></svg>;
    case 'requests':
      return <svg {...s} viewBox="0 0 24 24"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" {...p}/></svg>;
    case 'approvals':
      return <svg {...s} viewBox="0 0 24 24"><path d="M9 11l3 3L22 4" {...p}/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" {...p}/></svg>;
    case 'activity':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12" {...p}/></svg>;
    case 'vault':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="11" width="18" height="11" rx="2" ry="2" {...p}/><path d="M7 11V7a5 5 0 0 1 10 0v4" {...p}/></svg>;
    case 'attainment':
      return <svg {...s} viewBox="0 0 24 24"><line x1="18" y1="20" x2="18" y2="10" {...p}/><line x1="12" y1="20" x2="12" y2="4" {...p}/><line x1="6" y1="20" x2="6" y2="14" {...p}/></svg>;
    case 'courseFile':
      return <svg {...s} viewBox="0 0 24 24"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" {...p}/></svg>;
    case 'figures':
      return <svg {...s} viewBox="0 0 24 24"><rect x="3" y="3" width="18" height="18" rx="2" ry="2" {...p}/><circle cx="8.5" cy="8.5" r="1.5" {...p}/><polyline points="21 15 16 10 5 21" {...p}/></svg>;
    case 'switch':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="15 3 21 3 21 9" {...p}/><polyline points="9 21 3 21 3 15" {...p}/><line x1="21" y1="3" x2="14" y2="10" {...p}/><line x1="3" y1="21" x2="10" y2="14" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'dashboard',   label: 'Dashboard',     icon: <Icon type="dashboard" />, description: 'Overview of your recent papers and quick actions' },
  { id: 'questions',   label: 'Question Bank', icon: <Icon type="questions" />, description: 'Institutional question repository' },
  { id: 'generate',    label: 'Generate Exam', icon: <Icon type="generate" />,  description: 'Draft OBE-aligned examination papers' },
  { id: 'courses',     label: 'My Courses',    icon: <Icon type="courses" />,    description: 'Assigned semester courses and units' },
  { id: 'figures',     label: 'Figures',       icon: <Icon type="figures" />,    description: 'Course diagrams, uploaded images & Draw.io studio' },
  { id: 'attainment',  label: 'Attainment',    icon: <Icon type="attainment" />, description: 'CO-PO mapping matrix, marks CSV and NBA attainment' },
  { id: 'courseFile',  label: 'Course File',   icon: <Icon type="courseFile" />, description: 'NBA/NAAC course file checklist and merged PDF' },
  { id: 'requests',    label: 'Requests',      icon: <Icon type="requests" />,   description: 'HOD paper requests and review queue' },
  { id: 'approvals',   label: 'Approvals',     icon: <Icon type="approvals" />, description: 'HOD sign-off queue and tamper-evident verification' },
  { id: 'allocations', label: 'Allocations',   icon: <Icon type="courses" />,   description: 'Assign courses to department faculty' },
  { id: 'vaultLogs',   label: 'Access Log',    icon: <Icon type="vault" />,     description: 'Sealed paper vault access and release audit log' },
  { id: 'activity',    label: 'Activity',      icon: <Icon type="activity" />,  description: 'Chronological audit timeline and versions' },
];

const FacultyLayout = ({ onLogout, currentUser }) => {
  const toast = useToast();
  const [activeTab, setActiveTab] = useState('dashboard');
  const [resumeExamId, setResumeExamId] = useState(null);
  const [initialCourseId, setInitialCourseId] = useState(null);
  const [requestContext, setRequestContext] = useState(null);
  const { headerText, featureFlags } = useContext(SettingsContext);
  const roleUpper = String(currentUser?.role || '').toUpperCase();
  const isHod = roleUpper === 'ROLE_HOD';
  const isHodOrAdmin = roleUpper === 'ROLE_HOD' || roleUpper === 'ROLE_ADMIN';

  const visibleNav = useMemo(() => (
    NAV.filter((item) => {
      if (item.id === 'questions') return Boolean(featureFlags?.questionBank);
      if (item.id === 'courses') return Boolean(featureFlags?.courseAllocation);
      if (item.id === 'figures') return featureFlags?.figures !== false;
      if (item.id === 'allocations') return isHod && Boolean(featureFlags?.courseAllocation);
      if (item.id === 'approvals' || item.id === 'vaultLogs') return isHodOrAdmin;
      return true;
    })
  ), [featureFlags, isHod, isHodOrAdmin]);

  // Redirect direct URL visits or active tabs for flagged-off features back to Dashboard
  useEffect(() => {
    const checkRoute = () => {
      const path = window.location.pathname.toLowerCase();
      const params = new URLSearchParams(window.location.search);
      const tabParam = (params.get('tab') || '').toLowerCase();
      const examIdParam = params.get('examId');
      if (examIdParam && !Number.isNaN(Number(examIdParam))) {
        setResumeExamId(Number(examIdParam));
        setActiveTab('generate');
        window.history.replaceState({}, '', '/faculty');
      } else if (['requests', 'courses', 'figures', 'activity', 'allocations', 'approvals', 'questions', 'attainment', 'coursefile', 'vaultlogs'].includes(tabParam)) {
        const mappedTab = tabParam === 'coursefile' ? 'courseFile' : (tabParam === 'vaultlogs' ? 'vaultLogs' : tabParam);
        if (!(mappedTab === 'courses' && !featureFlags?.courseAllocation)
            && !(mappedTab === 'questions' && !featureFlags?.questionBank)) {
          setActiveTab(mappedTab);
          window.history.replaceState({}, '', '/faculty');
        }
      }

      const blockedQuestions = !featureFlags?.questionBank
        && (path.includes('/faculty/questions') || tabParam === 'questions' || activeTab === 'questions');
      const blockedCourses = !featureFlags?.courseAllocation
        && (path.includes('/faculty/courses') || tabParam === 'courses' || activeTab === 'courses');

      if (blockedQuestions || blockedCourses) {
        window.history.replaceState({}, '', '/faculty');
        setActiveTab('dashboard');
        toast?.('This feature is not available yet', 'info');
      }
    };
    checkRoute();
    window.addEventListener('popstate', checkRoute);
    return () => window.removeEventListener('popstate', checkRoute);
  }, [featureFlags, activeTab, toast]);

  const handleSelectTab = (tabId) => {
    if (tabId === 'questions' && !featureFlags?.questionBank) {
      toast?.('This feature is not available yet', 'info');
      setActiveTab('dashboard');
      return;
    }
    if (tabId === 'courses' && !featureFlags?.courseAllocation) {
      toast?.('This feature is not available yet', 'info');
      setActiveTab('dashboard');
      return;
    }
    setResumeExamId(null);
    setInitialCourseId(null);
    setRequestContext(null);
    setActiveTab(tabId);
  };

  const handleResumeExam = (examId, reqCtx = null) => {
    setInitialCourseId(null);
    setRequestContext(reqCtx);
    setResumeExamId(examId);
    setActiveTab('generate');
  };

  const handleGenerateForCourse = (courseId) => {
    setResumeExamId(null);
    setRequestContext(null);
    setInitialCourseId(courseId);
    setActiveTab('generate');
  };

  const goToAdmin = () => {
    window.history.pushState({}, '', '/admin');
    window.dispatchEvent(new Event('popstate'));
  };

  const renderContent = () => {
    switch (activeTab) {
      case 'dashboard':
        return <FacultyDashboard onNavigate={handleSelectTab} onResumeExam={handleResumeExam} currentUser={currentUser} />;
      case 'generate':
        return (
          <ExamWizard
            currentUser={currentUser}
            resumeExamId={resumeExamId}
            initialCourseId={initialCourseId}
            requestContext={requestContext}
            onExit={() => handleSelectTab('dashboard')}
          />
        );
      case 'questions':
        return <QuestionBankPage currentUser={currentUser} />;
      case 'approvals':
        return isHodOrAdmin ? <ApprovalsQueuePage currentUser={currentUser} /> : null;
      case 'courses':
        return (
          <MyCourses
            currentUser={currentUser}
            onGenerateForCourse={handleGenerateForCourse}
          />
        );
      case 'figures':
        return <FigureLibraryPage currentUser={currentUser} />;
      case 'requests':
        return (
          <PaperRequestsPage
            currentUser={currentUser}
            onOpenWizardExam={handleResumeExam}
          />
        );
      case 'allocations':
        return isHod ? <CourseBuilder currentUser={currentUser} /> : null;
      case 'attainment':
        return <AttainmentPage currentUser={currentUser} />;
      case 'courseFile':
        return <CourseFilePage currentUser={currentUser} onNavigateTab={handleSelectTab} />;
      case 'vaultLogs':
        return isHodOrAdmin ? <VaultAccessLogPage currentUser={currentUser} /> : null;
      case 'activity':
        return <ActivityTimelinePage currentUser={currentUser} />;
      default:
        return <FacultyDashboard onNavigate={setActiveTab} currentUser={currentUser} />;
    }
  };

  const isAdmin = currentUser?.role === 'ROLE_ADMIN';

  return (
    <TopNavShell
      portalLabel="Faculty Portal"
      navItems={visibleNav}
      activeTab={activeTab}
      onSelectTab={handleSelectTab}
      currentUser={currentUser}
      onLogout={onLogout}
      switchPortalLabel={isAdmin ? 'Admin Portal' : null}
      onSwitchPortal={isAdmin ? goToAdmin : null}
      extraCommandItems={
        isAdmin
          ? [
              {
                id: 'switch-admin',
                label: 'Switch to Admin Portal',
                group: 'Portal',
                description: 'Manage users, curriculum, exam header, and settings',
                icon: <Icon type="switch" />,
                action: goToAdmin,
              },
            ]
          : []
      }
    >
      {headerText && (
        <div style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: '8px',
          padding: '5px 12px',
          borderRadius: '9999px',
          background: 'var(--surface)',
          border: '1px solid var(--border)',
          fontSize: '11px',
          fontFamily: 'var(--font-mono)',
          fontWeight: 600,
          letterSpacing: '0.06em',
          textTransform: 'uppercase',
          color: 'var(--text-muted)',
          marginBottom: '12px',
          boxShadow: 'var(--shadow-1)',
        }}>
          <span style={{ width: 6, height: 6, borderRadius: '50%', background: 'var(--primary)' }} />
          {headerText}
        </div>
      )}
      {renderContent()}
    </TopNavShell>
  );
};

export default FacultyLayout;
