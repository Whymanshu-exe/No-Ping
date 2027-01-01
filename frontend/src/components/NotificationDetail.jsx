import { useEffect, useState } from 'react';
import { ALLOWED_TRANSITIONS, formatDateTime } from '../api.js';
import StatusBadge from './StatusBadge.jsx';

export default function NotificationDetail({
  notification,
  busy,
  onClose,
  onTransition,
  onDelete,
}) {
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    setCopied(false);
  }, [notification?.id]);

  useEffect(() => {
    if (!notification) return;
    function handleKeyDown(event) {
      if (event.key === 'Escape') {
        onClose();
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [notification, onClose]);

  if (!notification) return null;

  const transitions = ALLOWED_TRANSITIONS[notification.status] || [];
  const current = notification.status;

  async function handleCopyId() {
    try {
      await navigator.clipboard.writeText(notification.id);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      setCopied(false);
    }
  }

  return (
    <aside className="inspector" aria-label="Notification inspector">
      <div className="inspector-header">
        <h2 className="inspector-title">Inspector</h2>
        <button type="button" className="btn btn-ghost btn-xs" onClick={onClose}>
          Close
        </button>
      </div>

      <div className="inspector-body">
        <div className="inspector-hero">
          <div className="inspector-badges">
            <StatusBadge status={current} />
            <span className="channel-tag">{notification.channel}</span>
          </div>
          <div className="inspector-recipient">{notification.recipient}</div>
          {notification.subject && (
            <div className="inspector-subject">{notification.subject}</div>
          )}
        </div>

        <div className="inspector-section">
          <span className="inspector-label">Notification ID</span>
          <div className="id-copy-box">
            <span>{notification.id}</span>
            <button type="button" className="btn btn-xs" onClick={handleCopyId}>
              {copied ? 'Copied' : 'Copy ID'}
            </button>
          </div>
        </div>

        <div className="inspector-section">
          <span className="inspector-label">Metadata</span>
          <div className="inspector-kv">
            <div className="kv-row">
              <span className="kv-key">Channel</span>
              <span className="kv-val">{notification.channel}</span>
            </div>
            <div className="kv-row">
              <span className="kv-key">Status</span>
              <span className="kv-val">{current}</span>
            </div>
            <div className="kv-row">
              <span className="kv-key">Created</span>
              <span className="kv-val">{formatDateTime(notification.createdAt)}</span>
            </div>
          </div>
        </div>

        <div className="inspector-section">
          <span className="inspector-label">Lifecycle</span>
          <div className="state-flow" aria-label="Status transition flow">
            <span className={`flow-step ${current === 'PENDING' ? 'current pending' : ''}`}>
              PENDING
            </span>
            <span className="flow-arrow">→</span>
            <span className={`flow-step ${current === 'PROCESSING' ? 'current processing' : ''}`}>
              PROCESSING
            </span>
            <span className="flow-arrow">→</span>
            <span
              className={`flow-step ${
                current === 'SENT'
                  ? 'current sent'
                  : current === 'FAILED'
                    ? 'current failed'
                    : ''
              }`}
            >
              {current === 'FAILED' ? 'FAILED' : 'SENT'}
            </span>
          </div>
        </div>

        <div className="inspector-section">
          <span className="inspector-label">Message</span>
          <div className="message-box">{notification.message}</div>
        </div>
      </div>

      <div className="inspector-actions">
        {transitions.length > 0 ? (
          <div className="transition-buttons">
            {transitions.map((action) => (
              <button
                key={action.status}
                type="button"
                className={`btn ${
                  action.variant === 'primary'
                    ? 'btn-primary'
                    : action.variant === 'success'
                      ? 'btn-secondary'
                      : 'btn-danger-secondary'
                }`}
                disabled={busy}
                onClick={() => onTransition(notification.id, action.status)}
              >
                {action.label}
              </button>
            ))}
          </div>
        ) : (
          <div className="drawer-note" style={{ textAlign: 'center' }}>
            No further actions are available for this notification.
          </div>
        )}

        <button
          type="button"
          className="btn btn-danger btn-block"
          disabled={busy}
          onClick={() => onDelete(notification.id)}
        >
          Delete notification
        </button>
      </div>
    </aside>
  );
}
