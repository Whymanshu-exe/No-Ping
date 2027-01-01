import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ALLOWED_TRANSITIONS,
  CHANNELS,
  STATUSES,
  deleteNotification,
  fetchAllNotifications,
  fetchNotificationById,
  fetchNotificationsByRecipient,
  fetchNotificationsByStatus,
  formatDateTime,
  updateNotificationStatus,
} from '../api.js';
import NotificationForm from '../components/NotificationForm.jsx';
import NotificationDetail from '../components/NotificationDetail.jsx';
import StatusBadge from '../components/StatusBadge.jsx';

function sortNewestFirst(items) {
  return [...items].sort((a, b) => {
    const timeA = a.createdAt ? new Date(a.createdAt).getTime() : 0;
    const timeB = b.createdAt ? new Date(b.createdAt).getTime() : 0;
    return timeB - timeA;
  });
}

function buildCounts(items) {
  const counts = {
    ALL: items.length,
    PENDING: 0,
    PROCESSING: 0,
    SENT: 0,
    FAILED: 0,
  };
  for (const item of items) {
    if (item.status in counts) {
      counts[item.status] += 1;
    }
  }
  return counts;
}

function shortId(id) {
  if (!id) return '—';
  return id.length > 13 ? `${id.slice(0, 8)}…${id.slice(-4)}` : id;
}

const QUEUE_LABELS = {
  ALL: 'All Notifications',
  PENDING: 'Pending Queue',
  PROCESSING: 'Processing',
  SENT: 'Sent',
  FAILED: 'Failed',
};

export default function Dashboard() {
  const [notifications, setNotifications] = useState([]);
  const [counts, setCounts] = useState({
    ALL: 0,
    PENDING: 0,
    PROCESSING: 0,
    SENT: 0,
    FAILED: 0,
  });

  // Backend query mode: ALL | STATUS | RECIPIENT | ID
  const [filterMode, setFilterMode] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('PENDING');
  const [lookupMode, setLookupMode] = useState('RECIPIENT');
  const [searchInput, setSearchInput] = useState('');

  // Client-side channel slice
  const [channelFilter, setChannelFilter] = useState('ALL');

  const [loading, setLoading] = useState(true);
  const [apiOnline, setApiOnline] = useState(true);
  const [busyId, setBusyId] = useState(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [selected, setSelected] = useState(null);
  const [composeOpen, setComposeOpen] = useState(false);

  const loadNotifications = useCallback(
    async (mode = filterMode, value = null) => {
      setLoading(true);
      setError('');
      try {
        let data = [];
        if (mode === 'ALL') {
          data = await fetchAllNotifications();
          const list = Array.isArray(data) ? data : [];
          setCounts(buildCounts(list));
          setNotifications(sortNewestFirst(list));
        } else if (mode === 'STATUS') {
          const targetStatus = value ?? statusFilter;
          data = await fetchNotificationsByStatus(targetStatus);
          setNotifications(sortNewestFirst(Array.isArray(data) ? data : []));
        } else if (mode === 'RECIPIENT') {
          const recipient = (value ?? searchInput).trim();
          if (!recipient) {
            setError('Enter an exact recipient value to search.');
            setLoading(false);
            return;
          }
          data = await fetchNotificationsByRecipient(recipient);
          setNotifications(sortNewestFirst(Array.isArray(data) ? data : []));
        } else if (mode === 'ID') {
          const id = (value ?? searchInput).trim();
          if (!id) {
            setError('Enter a notification UUID to look up.');
            setLoading(false);
            return;
          }
          const single = await fetchNotificationById(id);
          setNotifications(single ? [single] : []);
        }
        setApiOnline(true);
      } catch (err) {
        if (err.status === 0) {
          setApiOnline(false);
        }
        if (err.status === 404) {
          setNotifications([]);
        }
        setError(err.message || 'Failed to load notifications.');
      } finally {
        setLoading(false);
      }
    },
    [filterMode, statusFilter, searchInput]
  );

  useEffect(() => {
    loadNotifications('ALL');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function showNotice(message) {
    setNotice(message);
    setTimeout(() => {
      setNotice((prev) => (prev === message ? '' : prev));
    }, 3000);
  }

  function handleSelectQueue(target) {
    setError('');
    setSearchInput('');
    if (target === 'ALL') {
      setFilterMode('ALL');
      loadNotifications('ALL');
    } else {
      setFilterMode('STATUS');
      setStatusFilter(target);
      loadNotifications('STATUS', target);
    }
  }

  function handleLookupSubmit(event) {
    event.preventDefault();
    const trimmed = searchInput.trim();
    if (!trimmed) {
      handleResetFilters();
      return;
    }
    setFilterMode(lookupMode);
    loadNotifications(lookupMode, trimmed);
  }

  function handleResetFilters() {
    setFilterMode('ALL');
    setSearchInput('');
    setChannelFilter('ALL');
    setError('');
    loadNotifications('ALL');
  }

  function handleCreated(created) {
    setError('');
    setApiOnline(true);
    showNotice(`Queued notification ${shortId(created.id)}`);
    setCounts((prev) => ({
      ...prev,
      ALL: prev.ALL + 1,
      [created.status]: (prev[created.status] || 0) + 1,
    }));

    const matchesCurrentFilter =
      filterMode === 'ALL' ||
      (filterMode === 'STATUS' && statusFilter === created.status) ||
      (filterMode === 'RECIPIENT' && searchInput.trim() === created.recipient);

    if (matchesCurrentFilter) {
      setNotifications((prev) => sortNewestFirst([created, ...prev]));
    }
    setSelected(created);
  }

  async function handleTransition(id, nextStatus) {
    setBusyId(id);
    setError('');
    try {
      const updated = await updateNotificationStatus(id, nextStatus);
      const previous =
        notifications.find((n) => n.id === id) || (selected?.id === id ? selected : null);

      if (previous && previous.status !== updated.status) {
        setCounts((prev) => ({
          ...prev,
          [previous.status]: Math.max(0, (prev[previous.status] || 0) - 1),
          [updated.status]: (prev[updated.status] || 0) + 1,
        }));
      }

      setNotifications((prev) => {
        if (filterMode === 'STATUS' && updated.status !== statusFilter) {
          return prev.filter((item) => item.id !== id);
        }
        return prev.map((item) => (item.id === id ? updated : item));
      });

      if (selected?.id === id) {
        setSelected(updated);
      }
      showNotice(`${shortId(id)} → ${updated.status}`);
    } catch (err) {
      setError(err.message || 'Failed to update status.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleDelete(id) {
    if (!window.confirm('Delete this notification permanently?')) return;

    setBusyId(id);
    setError('');
    try {
      await deleteNotification(id);
      const removed =
        notifications.find((n) => n.id === id) || (selected?.id === id ? selected : null);

      if (removed) {
        setCounts((prev) => ({
          ...prev,
          ALL: Math.max(0, prev.ALL - 1),
          [removed.status]: Math.max(0, (prev[removed.status] || 0) - 1),
        }));
      }

      setNotifications((prev) => prev.filter((item) => item.id !== id));
      if (selected?.id === id) {
        setSelected(null);
      }
      showNotice(`Deleted ${shortId(id)}`);
    } catch (err) {
      setError(err.message || 'Failed to delete notification.');
    } finally {
      setBusyId(null);
    }
  }

  const visibleNotifications = useMemo(() => {
    if (channelFilter === 'ALL') return notifications;
    return notifications.filter((item) => item.channel === channelFilter);
  }, [notifications, channelFilter]);

  const deliveryRate = useMemo(() => {
    const completed = (counts.SENT || 0) + (counts.FAILED || 0);
    if (completed === 0) return '—';
    return `${Math.round((counts.SENT / completed) * 100)}%`;
  }, [counts.SENT, counts.FAILED]);

  const viewTitle = useMemo(() => {
    if (filterMode === 'ALL') return 'All Notifications';
    if (filterMode === 'STATUS') return QUEUE_LABELS[statusFilter] || statusFilter;
    if (filterMode === 'RECIPIENT') return 'Recipient Lookup';
    return 'ID Lookup';
  }, [filterMode, statusFilter]);

  return (
    <div className="workspace">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <span className="brand-mark" aria-hidden="true">
            <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
              <path
                d="M2.5 8H5.5L7.2 3.5L9.5 12.5L11.2 8H13.5"
                stroke="currentColor"
                strokeWidth="1.6"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
            </svg>
          </span>
          <div className="brand-text">
            <span className="brand-name">No-Ping</span>
            <span className="brand-sub">Notification console</span>
          </div>
        </div>

        <div className="sidebar-section">
          <div className="sidebar-heading">Queues</div>
          <nav className="nav-list" aria-label="Notification queues">
            {['ALL', ...STATUSES].map((key) => {
              const isActive =
                (key === 'ALL' && filterMode === 'ALL') ||
                (key !== 'ALL' && filterMode === 'STATUS' && statusFilter === key);
              return (
                <button
                  key={key}
                  type="button"
                  className={`nav-item ${isActive ? 'active' : ''}`}
                  onClick={() => handleSelectQueue(key)}
                >
                  <span className="nav-item-left">
                    <span className={`nav-dot ${key.toLowerCase()}`} />
                    <span>{key === 'ALL' ? 'All' : key.charAt(0) + key.slice(1).toLowerCase()}</span>
                  </span>
                  <span className="nav-count">{counts[key] ?? 0}</span>
                </button>
              );
            })}
          </nav>
        </div>

  

        <div className="sidebar-footer">
          <div className="endpoint-row">
            <span className={`status-indicator ${apiOnline ? '' : 'offline'}`} aria-hidden="true" />
            <span>{apiOnline ? 'API connected' : 'API unreachable'}</span>
          </div>
          <div className="endpoint-path">/api/notifications</div>
        </div>
      </aside>

      <div className="main-column">
        <header className="topbar">
          <div className="topbar-title-group">
            <h1 className="topbar-title">Notifications</h1>
          </div>

          <div className="topbar-controls">
            <form className="lookup-form" onSubmit={handleLookupSubmit}>
              <select
                className="lookup-select"
                aria-label="Search type"
                value={lookupMode}
                onChange={(e) => setLookupMode(e.target.value)}
              >
                <option value="RECIPIENT">Recipient</option>
                <option value="ID">Notification ID</option>
              </select>
              <input
                className="lookup-input"
                type="text"
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                placeholder={
                  lookupMode === 'RECIPIENT'
                    ? 'Search recipient'
                    : 'Search notification ID'
                }
              />
              <button type="submit" className="lookup-submit" disabled={loading}>
                Search
              </button>
            </form>

            <button
              type="button"
              className="btn"
              onClick={() => loadNotifications()}
              disabled={loading}
            >
              {loading ? 'Refreshing…' : 'Refresh'}
            </button>

            <button
              type="button"
              className="btn btn-primary"
              onClick={() => setComposeOpen(true)}
            >
              New notification
            </button>
          </div>
        </header>

        <section className="summary-strip" aria-label="Notification summary">
          <button
            type="button"
            className={`summary-item ${filterMode === 'ALL' ? 'active' : ''}`}
            onClick={() => handleSelectQueue('ALL')}
          >
            <span className="summary-label">Total</span>
            <span className="summary-value">{counts.ALL}</span>
          </button>

          {STATUSES.map((status) => (
            <button
              key={status}
              type="button"
              className={`summary-item ${
                filterMode === 'STATUS' && statusFilter === status ? 'active' : ''
              }`}
              onClick={() => handleSelectQueue(status)}
            >
              <span className="summary-label">{status.charAt(0) + status.slice(1).toLowerCase()}</span>
              <span className={`summary-value ${status.toLowerCase()}`}>
                {counts[status] ?? 0}
              </span>
            </button>
          ))}

          <div className="summary-item summary-rate">
            <div className="summary-rate-head">
              <span className="summary-label">Delivery rate</span>
              <span className="summary-value">{deliveryRate}</span>
            </div>
            <div className="rate-bar" aria-hidden="true">
              <span
                className="rate-bar-sent"
                style={{ width: deliveryRate === '—' ? '0%' : deliveryRate }}
              />
            </div>
            <span className="summary-sub">Sent out of completed deliveries</span>
          </div>
        </section>

        {(error || notice) && (
          <div className="banner-area">
            {error && (
              <div className="alert alert-error" role="alert">
                <span>{error}</span>
                <button
                  type="button"
                  className="alert-close"
                  onClick={() => setError('')}
                  aria-label="Dismiss error"
                >
                  ×
                </button>
              </div>
            )}
            {notice && (
              <div className="alert alert-success" role="status">
                <span>{notice}</span>
                <button
                  type="button"
                  className="alert-close"
                  onClick={() => setNotice('')}
                  aria-label="Dismiss notice"
                >
                  ×
                </button>
              </div>
            )}
          </div>
        )}

        <div className="table-toolbar">
          <div className="channel-tabs" role="tablist" aria-label="Channel filter">
            {[
              { key: 'ALL', label: 'All channels' },
              { key: 'EMAIL', label: 'Email' },
              { key: 'SMS', label: 'SMS' },
              { key: 'IN_APP', label: 'In-app' },
            ].map((tab) => (
              <button
                key={tab.key}
                type="button"
                role="tab"
                aria-selected={channelFilter === tab.key}
                className={`channel-tab ${channelFilter === tab.key ? 'active' : ''}`}
                onClick={() => setChannelFilter(tab.key)}
              >
                {tab.label}
              </button>
            ))}
          </div>

          <div className="toolbar-right">
            {filterMode !== 'ALL' && (
              <span className="active-query-tag">
                {filterMode === 'STATUS'
                  ? `Status: ${statusFilter.charAt(0) + statusFilter.slice(1).toLowerCase()}`
                  : `${lookupMode === 'ID' ? 'ID' : 'Recipient'}: ${searchInput.trim()}`}
                <button
                  type="button"
                  className="tag-clear"
                  onClick={handleResetFilters}
                  aria-label="Clear filter"
                >
                  Clear
                </button>
              </span>
            )}
            <span className="toolbar-count">{visibleNotifications.length} shown</span>
          </div>
        </div>

        <div className={`content-split ${selected ? 'with-inspector' : ''}`}>
          <div className="table-panel">
            {loading ? (
              <div className="empty-state">
                <h3>Loading notifications</h3>
                <p>Fetching records from the notification API.</p>
              </div>
            ) : visibleNotifications.length === 0 ? (
              <div className="empty-state">
                <h3>No notifications found</h3>
                <p>
                  {filterMode === 'ALL' && channelFilter === 'ALL'
                    ? 'Create a notification to see it appear here.'
                    : 'No records match the current filters.'}
                </p>
                {filterMode !== 'ALL' || channelFilter !== 'ALL' ? (
                  <button type="button" className="btn" onClick={handleResetFilters}>
                    Clear filters
                  </button>
                ) : (
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => setComposeOpen(true)}
                  >
                    New notification
                  </button>
                )}
              </div>
            ) : (
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Status</th>
                    <th>Recipient</th>
                    <th>Message</th>
                    <th>Created</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleNotifications.map((item) => {
                    const transitions = ALLOWED_TRANSITIONS[item.status] || [];
                    const isBusy = busyId === item.id;
                    const isSelected = selected?.id === item.id;
                    return (
                      <tr
                        key={item.id}
                        className={isSelected ? 'selected' : ''}
                        onClick={() => setSelected(item)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            setSelected(item);
                          }
                        }}
                        tabIndex={0}
                      >
                        <td>
                          <StatusBadge status={item.status} />
                        </td>
                        <td className="recipient-cell" title={item.recipient}>
                          {item.recipient}
                        </td>
                        <td className="content-cell">
                          {item.subject ? (
                            <>
                              <div className="content-subject">{item.subject}</div>
                              <div className="content-preview">{item.message}</div>
                            </>
                          ) : (
                            <div className="content-subject" style={{ fontWeight: 400 }}>
                              {item.message}
                            </div>
                          )}
                        </td>
                        <td className="date-cell">{formatDateTime(item.createdAt)}</td>
                        <td onClick={(e) => e.stopPropagation()}>
                          <div className="row-actions">
                            {transitions.map((action) => (
                              <button
                                key={action.status}
                                type="button"
                                className={`btn btn-sm ${
                                  action.variant === 'primary'
                                    ? 'btn-primary'
                                    : action.variant === 'success'
                                      ? 'btn-secondary'
                                      : 'btn-danger-secondary'
                                }`}
                                disabled={isBusy}
                                onClick={() => handleTransition(item.id, action.status)}
                              >
                                {action.status === 'PROCESSING'
                                  ? item.status === 'FAILED'
                                    ? 'Retry'
                                    : 'Process'
                                  : action.status === 'SENT'
                                    ? 'Sent'
                                    : 'Fail'}
                              </button>
                            ))}
                            <button
                              type="button"
                              className="btn btn-sm btn-quiet"
                              disabled={isBusy}
                              onClick={() => handleDelete(item.id)}
                            >
                              Delete
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            )}
          </div>

          <NotificationDetail
            notification={selected}
            busy={selected ? busyId === selected.id : false}
            onClose={() => setSelected(null)}
            onTransition={handleTransition}
            onDelete={handleDelete}
          />
        </div>
      </div>

      <NotificationForm
        open={composeOpen}
        onClose={() => setComposeOpen(false)}
        onCreated={handleCreated}
      />
    </div>
  );
}
