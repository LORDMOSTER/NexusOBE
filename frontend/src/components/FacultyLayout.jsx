import React, { useState, useContext, useEffect, useMemo } from 'react';
import { SettingsContext } from '../context/SettingsContext';
import { useToast } from './Notifications';
import FacultyDashboard from '../pages/faculty/FacultyDashboard';
import ExamWizard from '../pages/faculty/ExamWizard';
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
    case 'switch':
      return <svg {...s} viewBox="0 0 24 24"><polyline points="15 3 21 3 21 9" {...p}/><polyline points="9 21 3 21 3 15" {...p}/><line x1="21" y1="3" x2="14" y2="10" {...p}/><line x1="3" y1="21" x2="10" y2="14" {...p}/></svg>;
    default: return null;
  }
};

const NAV = [
  { id: 'dashboard', label: 'Dashboard',     icon: <Icon type="dashboard" />, description: 'Overview of your recent papers and quick actions' },
  { id: 'questions', label: 'Question Bank', icon: <Icon type="questions" />, description: 'Institutional question repository' },
  { id: 'generate',  label: 'Generate Exam', icon: <Icon type="generate" />,  description: 'Draft OBE-aligned examination papers' },
  { id: 'courses',   label: 'My Courses',    icon: <Icon type="courses" />,   description: 'Assigned semester courses and units' },
];

const FacultyLayout = ({ onLogout, currentUser }) => {
  const toast = useToast();
  const [activeTab, setActiveTab] = useState('dashboard');
  const [resumeExamId, setResumeExamId] = useState(null);
  const { headerText, featureFlags } = useContext(SettingsContext);

  const visibleNav = useMemo(() => (
    NAV.filter((item) => {
      if (item.id === 'questions') return Boolean(featureFlags?.questionBank);
      if (item.id === 'courses') return Boolean(featureFlags?.courseAllocation);
      return true;
    })
  ), [featureFlags]);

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
    setActiveTab(tabId);
  };

  const handleResumeExam = (examId) => {
    setResumeExamId(examId);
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
        return <ExamWizard currentUser={currentUser} resumeExamId={resumeExamId} onExit={() => handleSelectTab('dashboard')} />;
      case 'questions':
        return (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
            <PageHeader
              title="Question Bank Repository"
              description="Institutional question library categorized by Bloom's Taxonomy level and Course Outcomes."
            />
            <div style={{ maxWidth: '640px', width: '100%', margin: '0 auto' }}>
              <StatePanel
                title="Question Bank Module"
                description="Store, categorize, and pull authenticated questions into exams with cognitive taxonomy tags. Use the Exam Wizard to generate questions right now."
                actionLabel="Draft Exam Instead →"
                actionVariant="primary"
                onAction={() => setActiveTab('generate')}
              />
            </div>
          </div>
        );
      case 'courses':
        return (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', width: '100%' }}>
            <PageHeader
              title="Assigned Semester Courses"
              description="Courses and lab allocations assigned to you for the current academic session."
            />
            <div style={{ maxWidth: '640px', width: '100%', margin: '0 auto' }}>
              <StatePanel
                title="Course Allocation Directory"
                description="View assigned subject syllabi, unit topics, and student outcome performance matrices once assigned by your administrator."
                actionLabel="Back to Dashboard"
                onAction={() => setActiveTab('dashboard')}
              />
            </div>
          </div>
        );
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
