import { useEffect, useState } from 'react';
import { ShieldAlert } from 'lucide-react';

export type DisguiseMode = 'calculator' | 'clock';

interface DisguiseOverlayProps {
  mode: DisguiseMode;
  secretCode?: string;
  onUnlock: () => void;
  onPanicWipe: () => void;
}

const CALC_BUTTONS = [
  'C', '(', ')', '/',
  '7', '8', '9', '*',
  '4', '5', '6', '-',
  '1', '2', '3', '+',
  '0', '.', 'DEL', '=',
];

export function DisguiseOverlay({
  mode,
  secretCode = '1337',
  onUnlock,
  onPanicWipe,
}: DisguiseOverlayProps) {
  const [expr, setExpr] = useState('0');
  const [now, setNow] = useState(() => new Date());
  const [clockPin, setClockPin] = useState('');

  useEffect(() => {
    if (mode !== 'clock') return;
    const timer = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(timer);
  }, [mode]);

  const handleCalcKey = (key: string) => {
    if (key === 'C') {
      setExpr('0');
      return;
    }
    if (key === 'DEL') {
      setExpr((prev) => (prev.length <= 1 ? '0' : prev.slice(0, -1)));
      return;
    }
    if (key === '=') {
      if (expr === secretCode) {
        setExpr('0');
        onUnlock();
        return;
      }
      try {
        // Safe arithmetic evaluation for basic calculator
        if (/^[0-9+\-*/.() ]+$/.test(expr)) {
          const result = Function(`"use strict"; return (${expr})`)() as number;
          setExpr(Number.isFinite(result) ? String(result) : 'Error');
        } else {
          setExpr('Error');
        }
      } catch {
        setExpr('Error');
      }
      return;
    }

    setExpr((prev) => (prev === '0' || prev === 'Error' ? key : prev + key));
  };

  return (
    <div className="disguise-overlay">
      {mode === 'calculator' ? (
        <div className="calc-shell">
          <div className="calc-display">{expr}</div>
          <div className="calc-grid">
            {CALC_BUTTONS.map((btn) => (
              <button
                key={btn}
                type="button"
                className={`calc-key ${
                  ['/', '*', '-', '+'].includes(btn) ? 'op' : btn === '=' ? 'eq' : ''
                }`}
                onClick={() => handleCalcKey(btn)}
              >
                {btn}
              </button>
            ))}
          </div>
          <div
            style={{
              marginTop: 14,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              fontSize: 11,
              color: '#6b7280',
            }}
          >
            <span>Standard Calc v2.4</span>
            <button
              type="button"
              onClick={onPanicWipe}
              style={{ color: '#ef4444', display: 'inline-flex', alignItems: 'center', gap: 4 }}
              title="Panic Wipe Keys & Sign Out"
            >
              <ShieldAlert size={12} />
              Reset
            </button>
          </div>
        </div>
      ) : (
        <div className="clock-shell">
          <div className="clock-time">
            {now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
          </div>
          <div className="clock-date">
            {now.toLocaleDateString([], {
              weekday: 'long',
              month: 'long',
              day: 'numeric',
              year: 'numeric',
            })}
          </div>
          <div style={{ marginTop: 28, display: 'flex', gap: 8, justifyContent: 'center' }}>
            <input
              type="password"
              className="form-input"
              style={{ width: 140, textAlign: 'center', background: '#181b20' }}
              placeholder="PIN"
              value={clockPin}
              onChange={(e) => {
                const val = e.target.value;
                setClockPin(val);
                if (val === secretCode) {
                  setClockPin('');
                  onUnlock();
                }
              }}
            />
            <button type="button" className="btn-danger" onClick={onPanicWipe} title="Panic Wipe">
              <ShieldAlert size={15} />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
