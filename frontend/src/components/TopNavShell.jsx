import React, { useState, useEffect, useRef, useLayoutEffect, useMemo, useContext } from 'react';
import NexusLogo from './NexusLogo';
import CommandPalette from './CommandPalette';
import { SettingsContext } from '../context/SettingsContext';

const TopNavShell = ({
  portalLabel,
  navItems,
  activeTab,
  onSelectTab,
  currentUser,
  onLogout,
  switchPortalLabel,
  onSwitchPortal,
  extraCommandItems = [],
  children,
}) => {
  const [cmdOpen, setCmdOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const { reviewFocusMode } = useContext(SettingsContext) || {};

  const tabsRef = useRef(null);
  const tabBtnRefs = useRef({});
  const profileRef = useRef(null);
  const [indicator, setIndicator] = useState({ left: 0, width: 0, opacity: 0 });

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || portalLabel?.charAt(0) || 'N';
  const shortName = currentUser?.fullName?.split(' ')[0] || 'Account';

  // Sliding blush indicator measurement
  useLayoutEffect(() => {
    const updateIndicator = () => {
      const container = tabsRef.current;
      const activeEl = tabBtnRefs.current[activeTab];
      if (!container || !activeEl) {
        setIndicator(prev => ({ ...prev, opacity: 0 }));
        return;
      }
      const cRect = container.getBoundingClientRect();
      const aRect = activeEl.getBoundingClientRect();
      setIndicator({
        left: aRect.left - cRect.left,
        width: aRect.width,
        opacity: 1,
      });
    };
    updateIndicator();
    window.addEventListener('resize', updateIndicator);
    return () => window.removeEventListener('resize', updateIndicator);
  }, [activeTab, navItems]);

  // Global Ctrl+K / Cmd+K shortcut (locked during review focus mode)
  useEffect(() => {
    const handleKey = (e) => {
      if (reviewFocusMode) return;
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCmdOpen(prev => !prev);
      }
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [reviewFocusMode]);

  useEffect(() => {
    if (reviewFocusMode) {
      setCmdOpen(false);
      setDrawerOpen(false);
      setProfileOpen(false);
    }
  }, [reviewFocusMode]);

  // Close profile dropdown on outside click
  useEffect(() => {
    if (!profileOpen) return;
    const handleClick = (e) => {
      if (profileRef.current && !profileRef.current.contains(e.target)) {
        setProfileOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClick);
    return () => document.removeEventListener('mousedown', handleClick);
  }, [profileOpen]);

  const commandItems = useMemo(() => {
    const base = navItems.map(item => ({
      id: item.id,
      label: item.label,
      group: portalLabel,
      description: item.description,
      icon: item.icon,
      action: () => onSelectTab(item.id),
    }));
    return [...base, ...extraCommandItems];
  }, [navItems, portalLabel, onSelectTab, extraCommandItems]);

  return (
    <div className="nx-shell">
      {/* ── FLOATING WHITE PILL TOP BAR (greyed & disabled in Review focus mode) ── */}
      <div
        className="nx-topnav-wrapper"
        aria-disabled={reviewFocusMode ? 'true' : undefined}
        style={reviewFocusMode ? {
          pointerEvents: 'none',
          opacity: 0.35,
          filter: 'grayscale(0.5)',
          userSelect: 'none',
        } : undefined}
      >
        <header className="nx-topnav-pill">
          {/* Left: Brand Lockup */}
          <button
            type="button"
            className="nx-brand-btn"
            onClick={() => onSelectTab(navItems[0]?.id)}
          >
            <NexusLogo size={32} />
            <div>
              <div className="nx-brand-name">Nexus OBE</div>
              <div className="nx-brand-portal">{portalLabel}</div>
            </div>
          </button>

          {/* Center: Tabs with sliding blush indicator */}
          <nav className="nx-topnav-tabs" ref={tabsRef} aria-label="Primary navigation">
            <div
              className="nx-topnav-indicator"
              style={{
                transform: `translateX(${indicator.left}px)`,
                width: `${indicator.width}px`,
                opacity: indicator.opacity,
              }}
            />
            {navItems.map(item => {
              const isActive = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  ref={el => { tabBtnRefs.current[item.id] = el; }}
                  className={`nx-topnav-tab${isActive ? ' active' : ''}`}
                  onClick={() => onSelectTab(item.id)}
                >
                  <span>{item.label}</span>
                  {item.badge && <span className="nx-tab-ai-dot">{item.badge}</span>}
                </button>
              );
            })}
          </nav>

          {/* Right: Search, Notifications, Profile Menu, Mobile Drawer */}
          <div className="nx-topnav-actions">
            <button
              type="button"
              className="nx-search-trigger"
              onClick={() => setCmdOpen(true)}
              title="Quick jump (Ctrl+K)"
            >
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.9" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="11" cy="11" r="8" />
                <line x1="21" y1="21" x2="16.65" y2="16.65" />
              </svg>
              <span className="nx-search-label">Search</span>
              <span className="nx-kbd">Ctrl K</span>
            </button>

            <button
              type="button"
              className="nx-icon-circle-btn"
              title="Notifications"
              aria-label="Notifications"
            >
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
                <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
                <path d="M13.73 21a2 2 0 0 1-3.46 0" />
              </svg>
            </button>

            {/* Profile Menu */}
            <div style={{ position: 'relative' }} ref={profileRef}>
              <button
                type="button"
                className="nx-profile-trigger"
                onClick={() => setProfileOpen(prev => !prev)}
                aria-expanded={profileOpen}
                aria-haspopup="menu"
              >
                <div className="nx-avatar-circle">{initial}</div>
                <span className="nx-profile-name-short" style={{ fontSize: '13px', fontWeight: 600, maxWidth: '110px', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  {shortName}
                </span>
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="var(--text-muted)" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <polyline points="6 9 12 15 18 9" />
                </svg>
              </button>

              {profileOpen && (
                <div className="nx-profile-menu" role="menu">
                  <div style={{ paddingBottom: '14px', marginBottom: '14px', borderBottom: '1px solid var(--border)' }}>
                    <div style={{ fontFamily: 'var(--font-serif)', fontSize: '17px', fontWeight: 600, color: 'var(--text)', lineHeight: 1.25 }}>
                      {currentUser?.fullName || 'User'}
                    </div>
                    <div style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '4px', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {currentUser?.email || ''}
                    </div>
                    <div style={{ marginTop: '8px' }}>
                      <span className="badge badge-admin">{currentUser?.role?.replace('ROLE_', '') || portalLabel}</span>
                    </div>
                  </div>

                  <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                    {switchPortalLabel && onSwitchPortal && (
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        style={{ width: '100%', justifyContent: 'center' }}
                        onClick={() => { setProfileOpen(false); onSwitchPortal(); }}
                      >
                        {switchPortalLabel}
                      </button>
                    )}
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      style={{ width: '100%', justifyContent: 'center' }}
                      onClick={() => { setProfileOpen(false); onLogout(); }}
                    >
                      Sign Out
                    </button>
                  </div>
                </div>
              )}
            </div>

            {/* Mobile Drawer Trigger (< 1100px) */}
            <button
              type="button"
              className="nx-drawer-toggle"
              onClick={() => setDrawerOpen(true)}
              aria-label="Open navigation menu"
            >
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <line x1="3" y1="6" x2="21" y2="6" />
                <line x1="3" y1="12" x2="21" y2="12" />
                <line x1="3" y1="18" x2="21" y2="18" />
              </svg>
            </button>
          </div>
        </header>
      </div>

      {/* ── MAIN CONTENT ── */}
      <main className="page-container" style={{ flex: 1 }}>
        {children}
      </main>

      {/* ── MOBILE SLIDE-OUT DRAWER (< 1100px) ── */}
      {drawerOpen && (
        <div className="nx-drawer-backdrop" onClick={() => setDrawerOpen(false)}>
          <div className="nx-drawer-panel" onClick={e => e.stopPropagation()}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingBottom: '12px', borderBottom: '1px solid var(--border)' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                <NexusLogo size={28} />
                <div>
                  <div className="nx-brand-name">Nexus OBE</div>
                  <div className="nx-brand-portal">{portalLabel}</div>
                </div>
              </div>
              <button
                type="button"
                className="nx-icon-circle-btn"
                onClick={() => setDrawerOpen(false)}
                aria-label="Close navigation menu"
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <line x1="18" y1="6" x2="6" y2="18" />
                  <line x1="6" y1="6" x2="18" y2="18" />
                </svg>
              </button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '6px', flex: 1, overflowY: 'auto' }}>
              {navItems.map(item => (
                <button
                  key={item.id}
                  type="button"
                  className={`nx-drawer-item${activeTab === item.id ? ' active' : ''}`}
                  onClick={() => { onSelectTab(item.id); setDrawerOpen(false); }}
                >
                  {item.icon}
                  <span>{item.label}</span>
                  {item.badge && <span className="nx-tab-ai-dot" style={{ marginLeft: 'auto' }}>{item.badge}</span>}
                </button>
              ))}
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', paddingTop: '16px', borderTop: '1px solid var(--border)' }}>
              {switchPortalLabel && onSwitchPortal && (
                <button
                  type="button"
                  className="btn btn-secondary"
                  style={{ width: '100%' }}
                  onClick={() => { setDrawerOpen(false); onSwitchPortal(); }}
                >
                  {switchPortalLabel}
                </button>
              )}
              <button
                type="button"
                className="btn btn-danger"
                style={{ width: '100%' }}
                onClick={() => { setDrawerOpen(false); onLogout(); }}
              >
                Sign Out
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── COMMAND PALETTE (Ctrl+K) ── */}
      <CommandPalette
        isOpen={cmdOpen}
        onClose={() => setCmdOpen(false)}
        items={commandItems}
        onSelect={item => item.action && item.action()}
      />
    </div>
  );
};

export default TopNavShell;
