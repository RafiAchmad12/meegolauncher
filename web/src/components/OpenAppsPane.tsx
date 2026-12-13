import React, { useState } from 'react';
import type { OpenAppTask } from '../types/meego';
import { SquircleIcon } from './SquircleIcon';

interface OpenAppsPaneProps {
  tasks: OpenAppTask[];
  columns: 2 | 3;
  onToggleColumns: () => void;
  onCloseTask: (taskId: string) => void;
  onFocusTask: (task: OpenAppTask) => void;
  onCloseAll: () => void;
}

export const OpenAppsPane: React.FC<OpenAppsPaneProps> = ({
  tasks,
  columns,
  onToggleColumns,
  onCloseTask,
  onFocusTask,
  onCloseAll,
}) => {
  const [dragOffsets, setDragOffsets] = useState<Record<string, number>>({});
  const [dragStart, setDragStart] = useState<{ id: string; startY: number; startTime: number } | null>(
    null,
  );

  const handlePointerDown = (id: string, e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('button.task-close-btn')) return;
    setDragStart({ id, startY: e.clientY, startTime: e.timeStamp });
  };

  const handlePointerMove = (id: string, e: React.PointerEvent) => {
    if (!dragStart || dragStart.id !== id) return;
    const dy = Math.min(0, e.clientY - dragStart.startY);
    if (dy < -10) {
      e.stopPropagation();
      setDragOffsets((prev) => ({ ...prev, [id]: dy }));
    }
  };

  const handlePointerUp = (id: string, e: React.PointerEvent) => {
    if (!dragStart || dragStart.id !== id) return;
    const dy = dragOffsets[id] ?? 0;
    const dt = Math.max(1, e.timeStamp - dragStart.startTime);
    const velocity = Math.abs(dy) / dt; // px/ms

    // Upward flick gesture kills/dismisses the card
    if (dy < -75 || (dy < -30 && velocity > 0.45)) {
      onCloseTask(id);
    }

    setDragOffsets((prev) => {
      const next = { ...prev };
      delete next[id];
      return next;
    });
    setDragStart(null);
  };

  return (
    <section className="meego-pane open-apps-pane" aria-label="Open Applications Switcher">
      <div className="open-apps-header">
        <div>
          <h2 className="open-apps-title">Open Applications</h2>
          <p className="open-apps-subtitle">Flick card up to close · {tasks.length} running</p>
        </div>
        <div className="open-apps-actions">
          <button
            type="button"
            className="n9-pill-btn"
            onClick={onToggleColumns}
            title="Toggle 2-column vs 3-column overview"
          >
            {columns === 2 ? '3-Col' : '2-Col'}
          </button>
          {tasks.length > 0 && (
            <button type="button" className="n9-pill-btn subtle" onClick={onCloseAll}>
              Clear
            </button>
          )}
        </div>
      </div>

      {tasks.length === 0 ? (
        <div className="meego-card empty-events">
          No open applications. Swipe right to Applications to launch an app.
        </div>
      ) : (
        <div className={`open-apps-grid cols-${columns}`}>
          {tasks.map((task) => {
            const dy = dragOffsets[task.id] ?? 0;
            const opacity = Math.max(0.2, 1 + dy / 150);

            return (
              <div
                key={task.id}
                className="meego-card task-card"
                style={{
                  transform: dy ? `translateY(${dy}px) scale(${1 + dy / 900})` : undefined,
                  opacity,
                }}
                onPointerDown={(e) => handlePointerDown(task.id, e)}
                onPointerMove={(e) => handlePointerMove(task.id, e)}
                onPointerUp={(e) => handlePointerUp(task.id, e)}
                onPointerCancel={(e) => handlePointerUp(task.id, e)}
                onClick={() => {
                  if (Math.abs(dy) < 5) onFocusTask(task);
                }}
              >
                <div className="task-card-head">
                  <div className="task-card-identity">
                    <SquircleIcon glyph={task.glyph} gradient={task.gradient} size={24} />
                    <span className="task-app-name">{task.appName}</span>
                  </div>
                  <button
                    type="button"
                    className="task-close-btn"
                    onClick={(e) => {
                      e.stopPropagation();
                      onCloseTask(task.id);
                    }}
                    aria-label={`Close ${task.appName}`}
                  >
                    ✕
                  </button>
                </div>

                <div className="task-preview-surface">
                  <div className="task-preview-title">{task.previewTitle}</div>
                  {task.previewLines.map((line, i) => (
                    <div key={i} className="task-preview-line">
                      {line}
                    </div>
                  ))}
                </div>

                <div className="task-footer">{task.lastActive}</div>
              </div>
            );
          })}
        </div>
      )}
    </section>
  );
};
