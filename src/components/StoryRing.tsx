import React from 'react';

interface StoryRingProps {
  hasUnseenStory: boolean;
  size?: number; // in pixels
  isUserStory?: boolean;
  onAddStory?: () => void;
  onClick?: () => void;
  avatarUrl: string;
  name: string;
  badgePlus?: boolean;
}

export function StoryRing({
  hasUnseenStory,
  size = 64,
  isUserStory = false,
  onAddStory,
  onClick,
  avatarUrl,
  name,
  badgePlus = false,
}: StoryRingProps) {
  return (
    <div className="relative inline-flex flex-col items-center cursor-pointer group" onClick={onClick}>
      <div 
        className="relative rounded-full flex items-center justify-center p-[2.5px]"
        style={{ 
          width: size, 
          height: size,
          background: hasUnseenStory 
            ? 'linear-gradient(135deg, #F58529, #DD2A7A, #8134AF)' 
            : 'rgba(255, 255, 255, 0.15)'
        }}
      >
        {/* Inner background to create ring effect */}
        <div className="w-full h-full rounded-full bg-[#14060C] p-[2px] flex items-center justify-center">
          {/* Profile Avatar Image */}
          <div className="w-full h-full rounded-full overflow-hidden bg-[#2B0F1E]">
            <img
              src={avatarUrl}
              alt={name}
              className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-200"
              onError={(e) => {
                (e.currentTarget as HTMLImageElement).src = 'https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=150';
              }}
            />
          </div>
        </div>

        {/* Plus badge for user story */}
        {(isUserStory || badgePlus) && (
          <div
            onClick={(e) => {
              if (onAddStory) {
                e.stopPropagation();
                onAddStory();
              }
            }}
            className="absolute bottom-0 right-0 w-5 h-5 rounded-full bg-[#E0245E] flex items-center justify-center text-white text-xs font-bold border-2 border-[#14060C] shadow-md hover:scale-110 transition-transform cursor-pointer z-10"
            title="Add to story"
          >
            +
          </div>
        )}
      </div>
      {name && (
        <span className="mt-1 text-[11px] font-medium text-[#F8E8EE]/90 truncate max-w-[72px] text-center">
          {name}
        </span>
      )}
    </div>
  );
}

