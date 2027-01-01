const STATUS_LABELS = {
  PENDING: 'Pending',
  PROCESSING: 'Processing',
  SENT: 'Sent',
  FAILED: 'Failed',
};

export default function StatusBadge({ status }) {
  const key = (status || '').toLowerCase();
  const label = STATUS_LABELS[status] || status || 'Unknown';
  return (
    <span className={`status-badge ${key}`}>
      <span className="status-dot" aria-hidden="true" />
      <span>{label}</span>
    </span>
  );
}
