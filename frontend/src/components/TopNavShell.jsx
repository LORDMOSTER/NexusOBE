import React, { useState, useEffect, useRef, useLayoutEffect, useMemo, useContext, useCallback } from 'react';
import NexusLogo from './NexusLogo';
import CommandPalette from './CommandPalette';
import { SettingsContext } from '../context/SettingsContext';

function formatNotifTime(iso) {
  if (!iso) return '';
  const dt = new Date(iso);
  if (Number.isNaN(dt.getTime())) return '';
  const mins = Math.round((Date.now() - dt.getTime()) / 60000);
  if (mins < 1) return 'Just now';
  if (mins < 60) return `${mins}m ago`;
  const hrs = Math.round(mins / 60);
  if (hrs < 24) return `${hrs}h ago`;
  return dt.toLocaleDateString('en-IN', { day: '2-digit', month: 'short' });
}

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
  const [notifOpen, setNotifOpen] = useState(false);
  const [moreOpen, setMoreOpen] = useState(false);
  const [notifications, setNotifications] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [visibleCount, setVisibleCount] = useState(() => navItems.length);
  const { reviewFocusMode } = useContext(SettingsContext) || {};

  const tabsSlotRef = useRef(null);
  const tabsRef = useRef(null);
  const tabBtnRefs = useRef({});
  const measureTabRefs = useRef({});
  const measureMoreRef = useRef(null);
  const moreRef = useRef(null);
  const moreBtnRef = useRef(null);
  const profileRef = useRef(null);
  const notifRef = useRef(null);
  const [indicator, setIndicator] = useState({ left: 0, width: 0, opacity: 0 });

  const authHeaders = useMemo(() => {
    const h = {};
    if (currentUser?.id) h['X-User-Id'] = String(currentUser.id);
    if (currentUser?.facultyId) h['X-Faculty-Id'] = currentUser.facultyId;
    if (currentUser?.role) h['X-User-Role'] = currentUser.role;
    return h;
  }, [currentUser]);

  const fetchNotifications = useCallback(async () => {
    if (!currentUser?.facultyId && !currentUser?.id) return;
    try {
      const res = await fetch('http://localhost:8080/api/notifications?limit=25', { headers: authHeaders });
      if (!res.ok) return;
      const data = await res.json();
      setUnreadCount(Number(data.unreadCount || 0));
      setNotifications(Array.isArray(data.items) ? data.items : []);
    } catch {
      // Non-fatal
    }
  }, [currentUser?.facultyId, currentUser?.id, authHeaders]);

  useEffect(() => {
    fetchNotifications();
    const timer = setInterval(() => {
      if (typeof document !== 'undefined' && document.hidden) return;
      fetchNotifications();
    }, 30000);
    return () => clearInterval(timer);
  }, [fetchNotifications]);

  const initial = currentUser?.fullName?.charAt(0)?.toUpperCase() || portalLabel?.charAt(0) || 'N';
  const shortName = currentUser?.fullName?.split(' ')[0] || 'Account';

  const visibleItems = useMemo(() => navItems.slice(0, visibleCount), [navItems, visibleCount]);
  const overflowItems = useMemo(() => navItems.slice(visibleCount), [navItems, visibleCount]);
  const isOverflowActive = useMemo(
    () => overflowItems.some(item => item.id === activeTab),
    [overflowItems, activeTab]
  );

  // Measure available slot width and fit tabs cleanly without overlapping right actions
  useLayoutEffect(() => {
    const computeVisible = () => {
      const slotEl = tabsSlotRef.current;
      if (!slotEl) return;
      const available = slotEl.clientWidth;
      if (available <= 0) {
        setVisibleCount(navItems.length);
        return;
      }

      const containerPad = 8; // 4px horizontal padding on .nx-topnav-tabs
      const gap = 2;
      const safety = 8;
      const widths = navItems.map(item => measureTabRefs.current[item.id]?.getBoundingClientRect().width || 0);
      const totalAll = containerPad + widths.reduce((sum, w) => sum + w, 0) + gap * Math.max(0, navItems.length - 1);

      if (totalAll <= available - safety) {
        setVisibleCount(navItems.length);
        return;
      }

      const moreW = measureMoreRef.current?.getBoundingClientRect().width || 88;
      const budget = available - safety - containerPad - moreW - gap;
      let used = 0;
      let count = 0;
      for (let i = 0; i < widths.length; i++) {
        const needed = widths[i] + (i > 0 ? gap : 0);
        if (used + needed <= budget) {
          used += needed;
          count += 1;
        } else {
          break;
        }
      }
      setVisibleCount(count);
    };

    let cancelled = false;
    computeVisible();
    let ro;
    if (typeof ResizeObserver !== 'undefined' && tabsSlotRef.current) {
      ro = new ResizeObserver(computeVisible);
      ro.observe(tabsSlotRef.current);
    }
    window.addEventListener('resize', computeVisible);
    document.fonts?.ready?.then(() => {
      if (!cancelled) computeVisible();
    });
    return () => {
      cancelled = true;
      ro?.disconnect();
      window.removeEventListener('resize', computeVisible);
    };
  }, [navItems]);

  // Sliding blush indicator measurement
  useLayoutEffect(() => {
    const updateIndicator = () => {
      const container = tabsRef.current;
      const activeEl = tabBtnRefs.current[activeTab] || (isOverflowActive ? moreBtnRef.current : null);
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
  }, [activeTab, visibleItems, isOverflowActive]);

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
      setNotifOpen(false);
      setMoreOpen(false);
    }
  }, [reviewFocusMode]);

  // Close profile, notifications, and More dropdowns on outside click / Escape
  useEffect(() => {
    if (!profileOpen && !notifOpen && !moreOpen) return;
    const handleClick = (e) => {
      if (profileOpen && profileRef.current && !profileRef.current.contains(e.target)) {
        setProfileOpen(false);
      }
      if (notifOpen && notifRef.current && !notifRef.current.contains(e.target)) {
        setNotifOpen(false);
      }
      if (moreOpen && moreRef.current && !moreRef.current.contains(e.target)) {
        setMoreOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') {
        setProfileOpen(false);
        setNotifOpen(false);
        setMoreOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClick);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleClick);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [profileOpen, notifOpen, moreOpen]);

  const markNotificationsRead = async (ids, all = false) => {
    try {
      const res = await fetch('http://localhost:8080/api/notifications/read', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...authHeaders },
        body: JSON.stringify({ ids, all }),
      });
      if (res.ok) {
        const data = await res.json();
        setUnreadCount(Number(data.unreadCount || 0));
        setNotifications((prev) => prev.map((n) => (
          all || (ids && ids.includes(n.id)) ? { ...n, read: true } : n
        )));
      }
    } catch {
      // Ignore
    }
  };

  const handleNotificationClick = (n) => {
    if (!n.read) {
      markNotificationsRead([n.id], false);
    }
    setNotifOpen(false);
    if (n.link) {
      const targetTab = n.link.includes('tab=approvals')
        ? 'approvals'
        : n.link.includes('tab=questions')
          ? 'questions'
          : n.link.includes('tab=requests')
            ? 'requests'
            : null;
      if (targetTab) {
        if (window.location.pathname.includes('/admin') && onSwitchPortal) {
          window.history.pushState({}, '', `/faculty?tab=${targetTab}`);
          window.dispatchEvent(new Event('popstate'));
        } else {
          onSelectTab?.(targetTab);
        }
      } else if (n.link.includes('examId=')) {
        window.history.pushState({}, '', n.link);
        window.dispatchEvent(new Event('popstate'));
      }
    }
  };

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
            onClick={() => { setMoreOpen(false); onSelectTab(navItems[0]?.id); }}
          >
            <NexusLogo size={32} />
            <div>
              <div className="nx-brand-name">Nexus OBE</div>
              <div className="nx-brand-portal">{portalLabel}</div>
            </div>
          </button>

          {/* Center: Tabs with responsive overflow into More menu */}
          <div className="nx-topnav-tabs-slot" ref={tabsSlotRef}>
            {/* Hidden intrinsic-width measurement strip */}
            <div className="nx-topnav-measure" aria-hidden="true">
              {navItems.map(item => (
                <button
                  key={item.id}
                  type="button"
                  tabIndex={-1}
                  ref={el => { measureTabRefs.current[item.id] = el; }}
                  className="nx-topnav-tab"
                >
                  <span>{item.label}</span>
                  {item.badge && <span className="nx-tab-ai-dot">{item.badge}</span>}
                </button>
              ))}
              <button type="button" tabIndex={-1} ref={measureMoreRef} className="nx-topnav-tab">
                <span>More</span>
                <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
                  <polyline points="6 9 12 15 18 9" />
                </svg>
              </button>
            </div>

            <nav className="nx-topnav-tabs" ref={tabsRef} aria-label="Primary navigation">
              <div
                className="nx-topnav-indicator"
                style={{
                  transform: `translateX(${indicator.left}px)`,
                  width: `${indicator.width}px`,
                  opacity: indicator.opacity,
                }}
              />
              {visibleItems.map(item => {
                const isActive = activeTab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    ref={el => { tabBtnRefs.current[item.id] = el; }}
                    className={`nx-topnav-tab${isActive ? ' active' : ''}`}
                    onClick={() => { setMoreOpen(false); onSelectTab(item.id); }}
                  >
                    <span>{item.label}</span>
                    {item.badge && <span className="nx-tab-ai-dot">{item.badge}</span>}
                  </button>
                );
              })}

              {overflowItems.length > 0 && (
                <div className="nx-topnav-more-wrap" ref={moreRef}>
                  <button
                    type="button"
                    ref={moreBtnRef}
                    className={`nx-topnav-tab${isOverflowActive ? ' active' : ''}`}
                    aria-expanded={moreOpen}
                    aria-haspopup="menu"
                    onClick={() => setMoreOpen(prev => !prev)}
                  >
                    <span>More</span>
                    <svg
                      width="13"
                      height="13"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="2.2"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      style={{ transform: moreOpen ? 'rotate(180deg)' : 'none', transition: 'transform 160ms ease' }}
                    >
                      <polyline points="6 9 12 15 18 9" />
                    </svg>
                  </button>

                  {moreOpen && (
                    <div className="nx-topnav-more-menu" role="menu">
                      {overflowItems.map(item => {
                        const isActive = activeTab === item.id;
                        return (
                          <button
                            key={item.id}
                            type="button"
                            role="menuitem"
                            className={`nx-topnav-more-item${isActive ? ' active' : ''}`}
                            onClick={() => { setMoreOpen(false); onSelectTab(item.id); }}
                          >
                            {item.icon}
                            <span>{item.label}</span>
                            {item.badge && <span className="nx-tab-ai-dot" style={{ marginLeft: 'auto' }}>{item.badge}</span>}
                          </button>
                        );
                      })}
                    </div>
                  )}
                </div>
              )}
            </nav>
          </div>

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

            {/* Notifications Bell & Popover */}
            <div style={{ position: 'relative' }} ref={notifRef}>
              <button
                type="button"
                className="nx-icon-circle-btn"
                title="Notifications"
                aria-label="Notifications"
                aria-expanded={notifOpen}
                onClick={() => {
                  const next = !notifOpen;
                  setNotifOpen(next);
                  if (next) fetchNotifications();
                }}
                style={{ position: 'relative' }}
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
                  <path d="M13.73 21a2 2 0 0 1-3.46 0" />
                </svg>
                {unreadCount > 0 && (
                  <span style={{
                    position: 'absolute',
                    top: '-4px',
                    right: '-4px',
                    minWidth: '17px',
                    height: '17px',
                    padding: '0 4px',
                    borderRadius: '9999px',
                    background: '#D11F2F',
                    color: '#FFFFFF',
                    fontSize: '10px',
                    fontWeight: 700,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    border: '2px solid #FFFFFF',
                  }}>
                    {unreadCount > 99 ? '99+' : unreadCount}
                  </span>
                )}
              </button>

              {notifOpen && (
                <div
                  className="nx-profile-menu"
                  role="dialog"
                  aria-label="Notifications"
                  style={{ width: '340px', maxWidth: 'calc(100vw - 32px)', padding: '14px', right: 0 }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingBottom: '10px', borderBottom: '1px solid var(--border)' }}>
                    <span style={{ fontFamily: 'var(--font-serif)', fontSize: '16px', fontWeight: 600, color: 'var(--text)' }}>
                      Notifications {unreadCount > 0 ? `(${unreadCount})` : ''}
                    </span>
                    {unreadCount > 0 && (
                      <button
                        type="button"
                        onClick={() => markNotificationsRead([], true)}
                        style={{ background: 'none', border: 'none', color: 'var(--primary)', fontSize: '12px', fontWeight: 600, cursor: 'pointer' }}
                      >
                        Mark all read
                      </button>
                    )}
                  </div>
                  <div style={{ maxHeight: '320px', overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '6px', marginTop: '8px' }}>
                    {notifications.length === 0 ? (
                      <div style={{ padding: '18px 8px', textAlign: 'center', fontSize: '13px', color: 'var(--text-muted)' }}>
                        You are all caught up.
                      </div>
                    ) : (
                      notifications.map((n) => (
                        <button
                          key={n.id}
                          type="button"
                          onClick={() => handleNotificationClick(n)}
                          style={{
                            textAlign: 'left',
                            padding: '10px 12px',
                            borderRadius: '12px',
                            border: `1px solid ${n.read ? 'transparent' : 'var(--border)'}`,
                            background: n.read ? 'transparent' : 'var(--tint)',
                            cursor: 'pointer',
                            display: 'flex',
                            flexDirection: 'column',
                            gap: '3px',
                          }}
                        >
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px' }}>
                            <span style={{ fontSize: '13px', fontWeight: n.read ? 500 : 700, color: 'var(--text)' }}>
                              {!n.read && <span style={{ color: 'var(--primary)', marginRight: '5px' }}>●</span>}
                              {n.title}
                            </span>
                            <span style={{ fontSize: '11px', color: 'var(--text-muted)', flexShrink: 0 }}>
                              {formatNotifTime(n.createdAt)}
                            </span>
                          </div>
                          {n.body && (
                            <span style={{ fontSize: '12px', color: 'var(--text-muted)', lineHeight: 1.4 }}>
                              {n.body}
                            </span>
                          )}
                        </button>
                      ))
                    )}
                  </div>
                </div>
              )}
            </div>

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
