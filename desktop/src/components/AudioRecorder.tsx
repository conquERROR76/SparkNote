import React, { useEffect, useRef, useState } from 'react';
import { Mic, Square, Play, Pause, Trash2, BookmarkPlus } from 'lucide-react';
import { AudioAttachment, LangCode } from '../types';
import { t } from '../i18n';
import { uid } from '../data/seed';

interface AudioRecorderProps {
  lang: LangCode;
  audios: AudioAttachment[];
  onChangeAudios: (audios: AudioAttachment[]) => void;
}

function formatMMSS(sec: number): string {
  const s = Math.max(0, Math.floor(sec));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

export const AudioRecorder: React.FC<AudioRecorderProps> = ({ lang, audios, onChangeAudios }) => {
  const [recording, setRecording] = useState(false);
  const [recSec, setRecSec] = useState(0);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [playingId, setPlayingId] = useState<string | null>(null);
  const [playTime, setPlayTime] = useState<Record<string, number>>({});
  const [markerInputs, setMarkerInputs] = useState<Record<string, string>>({});

  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const timerRef = useRef<number | null>(null);
  const recStartRef = useRef<number>(0);
  const audioElsRef = useRef<Record<string, HTMLAudioElement | null>>({});

  useEffect(() => {
    return () => {
      if (timerRef.current) window.clearInterval(timerRef.current);
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
        mediaRecorderRef.current.stop();
      }
    };
  }, []);

  const startRecording = async () => {
    setErrorMsg(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mr = new MediaRecorder(stream);
      chunksRef.current = [];
      recStartRef.current = Date.now();
      setRecSec(0);

      mr.ondataavailable = (ev) => {
        if (ev.data.size > 0) chunksRef.current.push(ev.data);
      };

      mr.onstop = () => {
        stream.getTracks().forEach((tr) => tr.stop());
        const blob = new Blob(chunksRef.current, { type: mr.mimeType || 'audio/webm' });
        const durationSec = Math.max(1, Math.round((Date.now() - recStartRef.current) / 1000));
        const reader = new FileReader();
        reader.onloadend = () => {
          const dataUrl = String(reader.result || '');
          const clip: AudioAttachment = {
            id: uid('aud'),
            name: `${t(lang, 'audioClip')} #${audios.length + 1}`,
            dataUrl,
            durationSec,
            createdAt: Date.now(),
            markers: []
          };
          onChangeAudios([clip, ...audios]);
        };
        reader.readAsDataURL(blob);
      };

      mediaRecorderRef.current = mr;
      mr.start();
      setRecording(true);
      timerRef.current = window.setInterval(() => {
        setRecSec(Math.floor((Date.now() - recStartRef.current) / 1000));
      }, 250);
    } catch {
      setErrorMsg(t(lang, 'micDenied'));
    }
  };

  const stopRecording = () => {
    if (timerRef.current) {
      window.clearInterval(timerRef.current);
      timerRef.current = null;
    }
    setRecording(false);
    if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
      mediaRecorderRef.current.stop();
    }
  };

  const togglePlay = (id: string) => {
    const el = audioElsRef.current[id];
    if (!el) return;
    if (playingId === id && !el.paused) {
      el.pause();
      setPlayingId(null);
    } else {
      Object.entries(audioElsRef.current).forEach(([k, other]) => {
        if (k !== id && other && !other.paused) other.pause();
      });
      el.play();
      setPlayingId(id);
    }
  };

  const addMarker = (clip: AudioAttachment) => {
    const el = audioElsRef.current[clip.id];
    const currentSec = el ? el.currentTime : playTime[clip.id] || 0;
    const label = (markerInputs[clip.id] || '').trim() || `[${formatMMSS(currentSec)}]`;
    const next = audios.map((a) =>
      a.id === clip.id
        ? { ...a, markers: [...a.markers, { id: uid('mrk'), timeSec: currentSec, label }] }
        : a
    );
    onChangeAudios(next);
    setMarkerInputs((m) => ({ ...m, [clip.id]: '' }));
  };

  const jumpToMarker = (clipId: string, sec: number) => {
    const el = audioElsRef.current[clipId];
    if (!el) return;
    el.currentTime = sec;
    el.play();
    setPlayingId(clipId);
  };

  const deleteClip = (clipId: string) => {
    onChangeAudios(audios.filter((a) => a.id !== clipId));
  };

  return (
    <div className="audio-workspace">
      <div className="audio-recorder-card">
        <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
          <div
            style={{
              width: 46,
              height: 46,
              borderRadius: '50%',
              background: recording ? 'var(--danger)' : 'color-mix(in srgb, var(--accent) 18%, transparent)',
              color: recording ? '#FFF' : 'var(--accent)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center'
            }}
          >
            <Mic size={22} />
          </div>
          <div>
            <div style={{ fontWeight: 800, fontSize: 15 }}>
              {recording ? t(lang, 'recording') : t(lang, 'modeAudio')}
            </div>
            <div style={{ fontSize: 13, color: 'var(--meta)', fontVariantNumeric: 'tabular-nums' }}>
              {recording ? formatMMSS(recSec) : `${audios.length} ${t(lang, 'audioClip')}`}
            </div>
          </div>
        </div>

        {!recording ? (
          <button className="btn-primary" onClick={startRecording}>
            <Mic size={15} />
            {t(lang, 'recordStart')}
          </button>
        ) : (
          <button className="btn-danger" onClick={stopRecording}>
            <Square size={14} />
            {t(lang, 'recordStop')}
          </button>
        )}
      </div>

      {errorMsg && (
        <div style={{ padding: '10px 14px', borderRadius: 10, background: 'color-mix(in srgb, var(--danger) 15%, transparent)', color: 'var(--danger)', fontSize: 13 }}>
          {errorMsg}
        </div>
      )}

      {audios.length === 0 ? (
        <div className="empty-state">
          <Mic size={30} style={{ opacity: 0.4 }} />
          <span>{t(lang, 'noAudioYet')}</span>
        </div>
      ) : (
        audios.map((clip) => {
          const cur = playTime[clip.id] || 0;
          const pct = clip.durationSec > 0 ? Math.min(100, (cur / clip.durationSec) * 100) : 0;
          const isPlaying = playingId === clip.id;
          return (
            <div key={clip.id} className="audio-clip-card">
              <audio
                ref={(el) => {
                  audioElsRef.current[clip.id] = el;
                }}
                src={clip.dataUrl}
                onTimeUpdate={(e) => {
                  const sec = e.currentTarget.currentTime;
                  setPlayTime((p) => ({ ...p, [clip.id]: sec }));
                }}
                onEnded={() => setPlayingId(null)}
              />

              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <button className="btn-primary" style={{ padding: '7px 10px' }} onClick={() => togglePlay(clip.id)}>
                    {isPlaying ? <Pause size={14} /> : <Play size={14} />}
                  </button>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 13.5 }}>{clip.name}</div>
                    <div style={{ fontSize: 11.5, color: 'var(--meta)', fontVariantNumeric: 'tabular-nums' }}>
                      {formatMMSS(cur)} / {formatMMSS(clip.durationSec)} • {new Date(clip.createdAt).toLocaleString()}
                    </div>
                  </div>
                </div>
                <button className="btn-ghost" style={{ color: 'var(--danger)' }} onClick={() => deleteClip(clip.id)} title={t(lang, 'deleteAudio')}>
                  <Trash2 size={15} />
                </button>
              </div>

              {/* Interactive waveform-styled progress bar */}
              <div
                style={{
                  height: 28,
                  display: 'flex',
                  alignItems: 'center',
                  gap: 3,
                  cursor: 'pointer'
                }}
                onClick={(e) => {
                  const rect = e.currentTarget.getBoundingClientRect();
                  const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
                  const el = audioElsRef.current[clip.id];
                  if (el) {
                    const dur = Number.isFinite(el.duration) && el.duration > 0 ? el.duration : clip.durationSec;
                    el.currentTime = ratio * dur;
                  }
                }}
              >
                {Array.from({ length: 42 }).map((_, idx) => {
                  const barPct = (idx / 42) * 100;
                  const h = 30 + ((idx * 37 + clip.durationSec * 11) % 68);
                  return (
                    <div
                      key={idx}
                      style={{
                        flex: 1,
                        height: `${h}%`,
                        borderRadius: 3,
                        background: barPct <= pct ? 'var(--accent)' : 'var(--line)'
                      }}
                    />
                  );
                })}
              </div>

              {/* Timestamped markers */}
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                {clip.markers.map((m) => (
                  <button key={m.id} className="marker-chip" onClick={() => jumpToMarker(clip.id, m.timeSec)}>
                    <strong style={{ color: 'var(--accent)' }}>[{formatMMSS(m.timeSec)}]</strong>
                    <span>{m.label}</span>
                  </button>
                ))}
              </div>

              <div style={{ display: 'flex', gap: 8 }}>
                <input
                  className="input"
                  style={{ flex: 1, padding: '6px 10px', fontSize: 12 }}
                  value={markerInputs[clip.id] || ''}
                  onChange={(e) => setMarkerInputs((m) => ({ ...m, [clip.id]: e.target.value }))}
                  placeholder={t(lang, 'markerPlaceholder')}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') addMarker(clip);
                  }}
                />
                <button className="btn-secondary" onClick={() => addMarker(clip)}>
                  <BookmarkPlus size={14} />
                  {t(lang, 'addMarker')} [{formatMMSS(cur)}]
                </button>
              </div>
            </div>
          );
        })
      )}
    </div>
  );
};
