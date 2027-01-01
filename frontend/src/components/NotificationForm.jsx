import { useEffect, useState } from 'react';
import { CHANNELS, createNotification } from '../api.js';

const RECIPIENT_PLACEHOLDERS = {
  EMAIL: 'user@example.com',
  SMS: '+15551234567',
  IN_APP: 'user-123',
};

export default function NotificationForm({ open, onClose, onCreated }) {
  const [channel, setChannel] = useState('EMAIL');
  const [recipient, setRecipient] = useState('');
  const [subject, setSubject] = useState('');
  const [message, setMessage] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!open) return;
    function handleKeyDown(event) {
      if (event.key === 'Escape') {
        onClose();
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [open, onClose]);

  if (!open) return null;

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');

    const nextErrors = {};
    if (!recipient.trim()) {
      nextErrors.recipient = 'Recipient cannot be empty';
    }
    if (subject.length > 150) {
      nextErrors.subject = 'Subject cannot exceed 150 characters';
    }
    if (!message.trim()) {
      nextErrors.message = 'Message is required';
    }

    if (Object.keys(nextErrors).length > 0) {
      setFieldErrors(nextErrors);
      return;
    }

    setFieldErrors({});
    setSubmitting(true);

    try {
      const payload = {
        recipient: recipient.trim(),
        channel,
        subject: subject.trim() || null,
        message: message.trim(),
      };
      const created = await createNotification(payload);
      setRecipient('');
      setSubject('');
      setMessage('');
      onCreated(created);
      onClose();
    } catch (err) {
      if (err.fieldErrors) {
        setFieldErrors(err.fieldErrors);
      } else {
        setError(err.message || 'Failed to create notification');
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      className="drawer-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="compose-drawer-title"
      onClick={onClose}
    >
      <div className="drawer" onClick={(e) => e.stopPropagation()}>
        <div className="drawer-header">
          <h2 id="compose-drawer-title">New notification</h2>
          <button type="button" className="btn btn-ghost btn-xs" onClick={onClose}>
            Esc / Close
          </button>
        </div>

        <form
          id="compose-notification-form"
          className="drawer-body"
          onSubmit={handleSubmit}
          noValidate
        >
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

          <div className="field">
            <label>Channel</label>
            <div className="channel-selector" role="group" aria-label="Notification channel">
              {CHANNELS.map((ch) => (
                <button
                  key={ch}
                  type="button"
                  className={`channel-option ${channel === ch ? 'active' : ''}`}
                  onClick={() => setChannel(ch)}
                >
                  {ch}
                </button>
              ))}
            </div>
            {fieldErrors.channel && (
              <span className="field-error">{fieldErrors.channel}</span>
            )}
          </div>

          <div className="field">
            <label htmlFor="recipient">
              <span>Recipient</span>
              <span className="hint">Required</span>
            </label>
            <input
              id="recipient"
              type="text"
              value={recipient}
              onChange={(e) => setRecipient(e.target.value)}
              placeholder={RECIPIENT_PLACEHOLDERS[channel]}
              autoComplete="off"
              autoFocus
            />
            {fieldErrors.recipient && (
              <span className="field-error">{fieldErrors.recipient}</span>
            )}
          </div>

          <div className="field">
            <label htmlFor="subject">
              <span>Subject</span>
              <span className="hint">{subject.length}/150, optional</span>
            </label>
            <input
              id="subject"
              type="text"
              value={subject}
              maxLength={150}
              onChange={(e) => setSubject(e.target.value)}
              placeholder="Account verification"
            />
            {fieldErrors.subject && (
              <span className="field-error">{fieldErrors.subject}</span>
            )}
          </div>

          <div className="field">
            <label htmlFor="message">
              <span>Message</span>
              <span className="hint">Required</span>
            </label>
            <textarea
              id="message"
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              placeholder="Enter notification payload text..."
            />
            {fieldErrors.message && (
              <span className="field-error">{fieldErrors.message}</span>
            )}
          </div>

          <div className="drawer-note">
            Creates a notification with status <code>Pending</code> and sends it to the API at <code>/api/notifications</code>.
          </div>
        </form>

        <div className="drawer-footer">
          <button type="button" className="btn" onClick={onClose} disabled={submitting}>
            Cancel
          </button>
          <button
            type="submit"
            form="compose-notification-form"
            className="btn btn-primary"
            disabled={submitting}
          >
            {submitting ? 'Creating...' : 'Create notification'}
          </button>
        </div>
      </div>
    </div>
  );
}
