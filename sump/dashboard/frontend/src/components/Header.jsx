import React from 'react';
import { Wifi, WifiOff } from 'lucide-react';

export default function Header({ isConnected, isLive, onToggleLive }) {
  return (
    <header className="h-14 bg-sump-surface border-b border-sump-border flex items-center justify-between px-6">
      <div className="flex items-center gap-3">
        <h1 className="text-sump-green font-bold text-lg tracking-wider">SUMP</h1>
        <span className="text-gray-500 text-sm">Dashboard</span>
      </div>

      <div className="flex items-center gap-4">
        <div className="flex items-center gap-2 text-sm">
          {isConnected ? (
            <Wifi size={14} className="text-sump-green" />
          ) : (
            <WifiOff size={14} className="text-gray-500" />
          )}
          <span className={isConnected ? 'text-sump-green' : 'text-gray-500'}>
            {isConnected ? 'Connected' : 'Disconnected'}
          </span>
        </div>

        <button
          onClick={onToggleLive}
          className={`px-3 py-1.5 rounded-md text-xs font-medium transition-colors ${
            isLive
              ? 'bg-sump-green/20 text-sump-green border border-sump-green/30'
              : 'bg-white/5 text-gray-400 border border-sump-border hover:text-gray-200'
          }`}
        >
          {isLive ? 'LIVE' : 'OFFLINE'}
        </button>
      </div>
    </header>
  );
}
