import React, { useEffect, useRef, useState } from 'react';
import { Undo2, Redo2, Trash2, Download, Eraser } from 'lucide-react';
import { DrawingStroke, LangCode, PaperStyle, PaperTone, PenType } from '../types';
import { t, TranslationKey } from '../i18n';
import { uid } from '../data/seed';
import { exportPngDataUrl } from '../storage/persistence';

interface DrawingCanvasProps {
  lang: LangCode;
  noteTitle: string;
  strokes: DrawingStroke[];
  paperStyle: PaperStyle;
  paperTone: PaperTone;
  onChangeStrokes: (strokes: DrawingStroke[]) => void;
  onExported?: () => void;
}

const PEN_TYPES: { id: PenType; labelKey: TranslationKey }[] = [
  { id: 'ballpoint', labelKey: 'penBallpoint' },
  { id: 'fountain', labelKey: 'penFountain' },
  { id: 'highlighter', labelKey: 'penHighlighter' },
  { id: 'pencil', labelKey: 'penPencil' },
  { id: 'dashed', labelKey: 'penDashed' },
  { id: 'neon', labelKey: 'penNeon' }
];

const PALETTE_COLORS = [
  '#F5F5F7',
  '#0D0D0F',
  '#FFDD00',
  '#FF453A',
  '#FF9F0A',
  '#30D158',
  '#45E0D2',
  '#0A84FF',
  '#BF5AF2',
  '#FF8FC8'
];

function drawStrokeOnCtx(ctx: CanvasRenderingContext2D, stroke: DrawingStroke) {
  if (stroke.points.length === 0) return;
  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.strokeStyle = stroke.color;
  ctx.fillStyle = stroke.color;
  ctx.lineWidth = stroke.width;
  ctx.globalAlpha = 1;
  ctx.setLineDash([]);
  ctx.shadowBlur = 0;

  if (stroke.pen === 'highlighter') {
    ctx.globalAlpha = 0.34;
    ctx.lineWidth = stroke.width * 3.4;
    ctx.lineCap = 'butt';
  } else if (stroke.pen === 'pencil') {
    ctx.globalAlpha = 0.72;
    ctx.lineWidth = Math.max(1.2, stroke.width * 0.85);
  } else if (stroke.pen === 'dashed') {
    ctx.setLineDash([stroke.width * 2.5, stroke.width * 2]);
  } else if (stroke.pen === 'neon') {
    ctx.shadowColor = stroke.color;
    ctx.shadowBlur = stroke.width * 3.2;
    ctx.lineWidth = stroke.width * 1.15;
  } else if (stroke.pen === 'fountain') {
    // Variable width along segments
    for (let i = 1; i < stroke.points.length; i++) {
      const p0 = stroke.points[i - 1];
      const p1 = stroke.points[i];
      const dist = Math.hypot(p1.x - p0.x, p1.y - p0.y);
      const dynW = Math.max(stroke.width * 0.45, Math.min(stroke.width * 1.85, stroke.width * 1.5 - dist * 0.04));
      ctx.beginPath();
      ctx.lineWidth = dynW;
      ctx.moveTo(p0.x, p0.y);
      ctx.lineTo(p1.x, p1.y);
      ctx.stroke();
    }
    ctx.restore();
    return;
  }

  ctx.beginPath();
  if (stroke.points.length === 1) {
    ctx.arc(stroke.points[0].x, stroke.points[0].y, ctx.lineWidth / 2, 0, Math.PI * 2);
    ctx.fill();
  } else {
    ctx.moveTo(stroke.points[0].x, stroke.points[0].y);
    for (let i = 1; i < stroke.points.length - 1; i++) {
      const midX = (stroke.points[i].x + stroke.points[i + 1].x) / 2;
      const midY = (stroke.points[i].y + stroke.points[i + 1].y) / 2;
      ctx.quadraticCurveTo(stroke.points[i].x, stroke.points[i].y, midX, midY);
    }
    const last = stroke.points[stroke.points.length - 1];
    ctx.lineTo(last.x, last.y);
    ctx.stroke();
  }

  if (stroke.pen === 'neon') {
    // Crisp bright inner core
    ctx.shadowBlur = 0;
    ctx.strokeStyle = '#FFFFFF';
    ctx.globalAlpha = 0.7;
    ctx.lineWidth = Math.max(1, stroke.width * 0.35);
    ctx.stroke();
  }

  ctx.restore();
}

function drawPaperBg(ctx: CanvasRenderingContext2D, width: number, height: number, style: PaperStyle, tone: PaperTone) {
  ctx.fillStyle = tone === 'light' ? '#FAFAFC' : '#141418';
  ctx.fillRect(0, 0, width, height);

  const lineColor = tone === 'light' ? 'rgba(13,13,15,0.1)' : 'rgba(255,255,255,0.08)';
  ctx.strokeStyle = lineColor;
  ctx.fillStyle = lineColor;
  ctx.lineWidth = 1;

  if (style === 'ruled') {
    for (let y = 32; y < height; y += 32) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
      ctx.stroke();
    }
  } else if (style === 'grid') {
    for (let x = 26; x < width; x += 26) {
      ctx.beginPath();
      ctx.moveTo(x, 0);
      ctx.lineTo(x, height);
      ctx.stroke();
    }
    for (let y = 26; y < height; y += 26) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(width, y);
      ctx.stroke();
    }
  } else if (style === 'dot') {
    for (let y = 22; y < height; y += 22) {
      for (let x = 22; x < width; x += 22) {
        ctx.beginPath();
        ctx.arc(x, y, 1.2, 0, Math.PI * 2);
        ctx.fill();
      }
    }
  }
}

export const DrawingCanvas: React.FC<DrawingCanvasProps> = ({
  lang,
  noteTitle,
  strokes,
  paperStyle,
  paperTone,
  onChangeStrokes,
  onExported
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);
  const [pen, setPen] = useState<PenType>('ballpoint');
  const [color, setColor] = useState<string>('#FFDD00');
  const [width, setWidth] = useState<number>(4);
  const [eraserMode, setEraserMode] = useState<boolean>(false);
  const [redoStack, setRedoStack] = useState<DrawingStroke[]>([]);
  const activeStrokeRef = useRef<DrawingStroke | null>(null);
  const isDrawingRef = useRef(false);

  const renderAll = (extra?: DrawingStroke | null) => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const dpr = window.devicePixelRatio || 1;
    const logicalW = canvas.width / dpr;
    const logicalH = canvas.height / dpr;
    ctx.save();
    ctx.scale(dpr, dpr);
    drawPaperBg(ctx, logicalW, logicalH, paperStyle, paperTone);
    for (const s of strokes) drawStrokeOnCtx(ctx, s);
    if (extra) drawStrokeOnCtx(ctx, extra);
    ctx.restore();
  };

  useEffect(() => {
    const resize = () => {
      const canvas = canvasRef.current;
      const stage = stageRef.current;
      if (!canvas || !stage) return;
      const rect = stage.getBoundingClientRect();
      const dpr = window.devicePixelRatio || 1;
      canvas.width = Math.max(300, Math.floor(rect.width * dpr));
      canvas.height = Math.max(300, Math.floor(rect.height * dpr));
      renderAll(activeStrokeRef.current);
    };
    resize();
    const obs = new ResizeObserver(resize);
    if (stageRef.current) obs.observe(stageRef.current);
    return () => obs.disconnect();
  }, [strokes, paperStyle, paperTone]);

  useEffect(() => {
    renderAll(activeStrokeRef.current);
  }, [strokes, paperStyle, paperTone]);

  const getPoint = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    return { x: e.clientX - rect.left, y: e.clientY - rect.top, p: e.pressure || 0.5 };
  };

  const eraseNear = (pt: { x: number; y: number }) => {
    const threshold = Math.max(14, width * 3);
    const remaining = strokes.filter(
      (s) => !s.points.some((p) => Math.hypot(p.x - pt.x, p.y - pt.y) < threshold)
    );
    if (remaining.length !== strokes.length) {
      onChangeStrokes(remaining);
    }
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    const pt = getPoint(e);
    isDrawingRef.current = true;
    if (eraserMode) {
      eraseNear(pt);
      return;
    }
    const newStroke: DrawingStroke = {
      id: uid('stk'),
      pen,
      color,
      width,
      points: [pt]
    };
    activeStrokeRef.current = newStroke;
    renderAll(newStroke);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!isDrawingRef.current) return;
    const pt = getPoint(e);
    if (eraserMode) {
      eraseNear(pt);
      return;
    }
    if (!activeStrokeRef.current) return;
    activeStrokeRef.current.points.push(pt);
    renderAll(activeStrokeRef.current);
  };

  const handlePointerUp = () => {
    if (!isDrawingRef.current) return;
    isDrawingRef.current = false;
    if (!eraserMode && activeStrokeRef.current) {
      const finished = activeStrokeRef.current;
      activeStrokeRef.current = null;
      onChangeStrokes([...strokes, finished]);
      setRedoStack([]);
    }
  };

  const handleUndo = () => {
    if (strokes.length === 0) return;
    const last = strokes[strokes.length - 1];
    onChangeStrokes(strokes.slice(0, -1));
    setRedoStack((r) => [last, ...r]);
  };

  const handleRedo = () => {
    if (redoStack.length === 0) return;
    const [next, ...rest] = redoStack;
    onChangeStrokes([...strokes, next]);
    setRedoStack(rest);
  };

  const handleExportPng = async () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const dataUrl = canvas.toDataURL('image/png');
    const safe = (noteTitle || 'sparknote-drawing').replace(/[^\w-]+/g, '_').slice(0, 40);
    const ok = await exportPngDataUrl(dataUrl, `${safe}.png`);
    if (ok && onExported) onExported();
  };

  return (
    <div className="draw-workspace">
      <div className="draw-toolbar">
        <div className="segmented">
          {PEN_TYPES.map((p) => (
            <button
              key={p.id}
              className={!eraserMode && pen === p.id ? 'active' : ''}
              onClick={() => {
                setEraserMode(false);
                setPen(p.id);
              }}
            >
              {t(lang, p.labelKey)}
            </button>
          ))}
        </div>

        <button
          className={eraserMode ? 'btn-primary' : 'btn-secondary'}
          style={{ padding: '5px 10px' }}
          onClick={() => setEraserMode((v) => !v)}
        >
          <Eraser size={14} />
          {t(lang, 'eraser')}
        </button>

        <div className="fmt-sep" />

        <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          {PALETTE_COLORS.map((c) => (
            <button
              key={c}
              className={`color-swatch ${!eraserMode && color === c ? 'active' : ''}`}
              style={{ background: c, boxShadow: c === '#0D0D0F' ? 'inset 0 0 0 1px #555' : undefined }}
              onClick={() => {
                setEraserMode(false);
                setColor(c);
              }}
            />
          ))}
        </div>

        <div className="fmt-sep" />

        <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: 'var(--meta)' }}>
          {t(lang, 'strokeWidth')} ({width}px)
          <input
            type="range"
            min={1}
            max={24}
            value={width}
            onChange={(e) => setWidth(Number(e.target.value))}
            style={{ width: 76, accentColor: 'var(--accent)' }}
          />
        </label>

        <div style={{ flex: 1 }} />

        <button className="btn-ghost" onClick={handleUndo} disabled={strokes.length === 0} title={t(lang, 'undo')}>
          <Undo2 size={15} />
        </button>
        <button className="btn-ghost" onClick={handleRedo} disabled={redoStack.length === 0} title={t(lang, 'redo')}>
          <Redo2 size={15} />
        </button>
        <button
          className="btn-ghost"
          style={{ color: 'var(--danger)' }}
          onClick={() => {
            onChangeStrokes([]);
            setRedoStack([]);
          }}
          title={t(lang, 'clearCanvas')}
        >
          <Trash2 size={15} />
        </button>
        <button className="btn-secondary" onClick={handleExportPng}>
          <Download size={14} />
          {t(lang, 'exportPng')}
        </button>
      </div>

      <div ref={stageRef} className="draw-stage">
        <canvas
          ref={canvasRef}
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onPointerCancel={handlePointerUp}
        />
      </div>
    </div>
  );
};
