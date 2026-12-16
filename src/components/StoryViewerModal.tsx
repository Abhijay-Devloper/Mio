import React, { useState, useEffect } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { X, Heart, Send, Sparkles, Eye, ChevronLeft, ChevronRight } from 'lucide-react';

interface StoryItem {
  id: string;
  mediaUrl: string;
  caption?: string;
  timestamp: string;
  seen: boolean;
}

interface StoryAuthor {
  id: string;
  name: string;
  username: string;
  avatar: string;
  stories: StoryItem[];
}

interface StoryViewerModalProps {
  author: StoryAuthor;
  onClose: () => void;
  onMarkSeen: (authorId: string) => void;
}

export function StoryViewerModal({ author, onClose, onMarkSeen }: StoryViewerModalProps) {
  const [currentIndex, setCurrentIndex] = useState(0);
  const [liked, setLiked] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [progress, setProgress] = useState(0);

  const currentStory = author.stories[currentIndex] || author.stories[0];

  // Auto progress story after 5 seconds
  useEffect(() => {
    setProgress(0);
    const interval = 50; // ms
    const totalTime = 5000; // 5s per story
    const step = (interval / totalTime) * 100;

    const timer = setInterval(() => {
      setProgress((prev) => {
        if (prev >= 100) {
          clearInterval(timer);
          if (currentIndex < author.stories.length - 1) {
            setCurrentIndex((c) => c + 1);
          } else {
            onMarkSeen(author.id);
            onClose();
          }
          return 100;
        }
        return prev + step;
      });
    }, interval);

    return () => clearInterval(timer);
  }, [currentIndex, author, onClose, onMarkSeen]);

// Only mark seen when the entire story playlist is finished, not on early close

  return (
    <motion.div
      initial={{ opacity: 0, scale: 0.95 }}
      animate={{ opacity: 1, scale: 1 }}
      exit={{ opacity: 0, scale: 0.95 }}
      className="absolute inset-0 z-50 bg-[#14060C] flex flex-col justify-between overflow-hidden"
    >
      {/* Background Media */}
      <div className="absolute inset-0 z-0 bg-[#1E0A14]">
        <img
          src={currentStory?.mediaUrl || author.avatar}
          alt="Story"
          className="w-full h-full object-cover"
          onError={(e) => {
            (e.currentTarget as HTMLImageElement).src = 'https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=800';
          }}
        />
        <div className="absolute inset-0 bg-gradient-to-b from-black/70 via-transparent to-black/80 pointer-events-none" />
      </div>

      {/* Top Header & Progress Bars */}
      <div className="relative z-20 pt-3 px-3 flex flex-col space-y-2">
        {/* Progress bars for multi-story */}
        <div className="flex space-x-1.5">
          {author.stories.map((story, idx) => (
            <div key={story.id} className="h-0.5 flex-1 bg-white/30 rounded-full overflow-hidden">
              <div
                className="h-full bg-white transition-all duration-75"
                style={{
                  width:
                    idx < currentIndex
                      ? '100%'
                      : idx === currentIndex
                      ? `${progress}%`
                      : '0%',
                }}
              />
            </div>
          ))}
        </div>

        {/* Author details */}
        <div className="flex items-center justify-between">
          <div className="flex items-center space-x-2.5">
            <img
              src={author.avatar}
              alt={author.name}
              className="w-9 h-9 rounded-full object-cover border border-white/20"
            />
            <div>
              <div className="flex items-center space-x-1.5">
                <span className="text-xs font-semibold text-white">{author.name}</span>
                <span className="text-[10px] text-white/60">{currentStory?.timestamp}</span>
              </div>
              <span className="text-[10px] text-[#FF8FA9]">@{author.username}</span>
            </div>
          </div>
          <button
            onClick={() => {
              if (currentIndex >= author.stories.length - 1) {
                onMarkSeen(author.id);
              }
              onClose();
            }}
            className="w-8 h-8 rounded-full bg-black/40 backdrop-blur-md flex items-center justify-center text-white/80 hover:text-white"
          >
            <X className="w-5 h-5" />
          </button>
        </div>
      </div>

      {/* Center navigation tap areas */}
      <div className="absolute inset-y-20 inset-x-0 z-10 flex justify-between pointer-events-none px-2">
        <button
          onClick={() => {
            if (currentIndex > 0) setCurrentIndex((c) => c - 1);
          }}
          className="pointer-events-auto w-12 h-full flex items-center justify-center text-white/20 hover:text-white/80 transition-colors"
        >
          {currentIndex > 0 && <ChevronLeft className="w-8 h-8 drop-shadow" />}
        </button>
        <button
          onClick={() => {
            if (currentIndex < author.stories.length - 1) {
              setCurrentIndex((c) => c + 1);
            } else {
              onMarkSeen(author.id);
              onClose();
            }
          }}
          className="pointer-events-auto w-12 h-full flex items-center justify-center text-white/20 hover:text-white/80 transition-colors"
        >
          {currentIndex < author.stories.length - 1 && <ChevronRight className="w-8 h-8 drop-shadow" />}
        </button>
      </div>

      {/* Story Caption / Overlay */}
      {currentStory?.caption && (
        <div className="relative z-20 mx-6 mb-20 px-4 py-2 bg-black/40 backdrop-blur-md rounded-2xl border border-white/10 text-center">
          <span className="text-xs font-medium text-white">{currentStory.caption}</span>
        </div>
      )}

      {/* Bottom Reply Composer */}
      <div className="relative z-20 pb-4 px-3 flex items-center space-x-2 bg-gradient-to-t from-black/90 via-black/50 to-transparent pt-4">
        <input
          type="text"
          value={replyText}
          onChange={(e) => setReplyText(e.target.value)}
          placeholder={`Reply to ${author.name}...`}
          className="flex-1 py-2.5 px-4 rounded-full bg-white/10 backdrop-blur-md border border-white/15 text-xs text-white placeholder-white/50 focus:outline-none focus:border-[#E0245E]"
        />
        <button
          onClick={() => {
            setLiked((prev) => !prev);
          }}
          className={`w-10 h-10 rounded-full flex items-center justify-center transition-colors ${
            liked ? 'bg-[#E0245E] text-white shadow-lg' : 'bg-white/10 text-white/80 hover:bg-white/20'
          }`}
        >
          <Heart className={`w-5 h-5 ${liked ? 'fill-current' : ''}`} />
        </button>
        {replyText.trim() && (
          <button
            onClick={() => {
              setReplyText('');
              onClose();
            }}
            className="w-10 h-10 rounded-full bg-[#E0245E] text-white flex items-center justify-center shadow-lg hover:scale-105 transition-transform"
          >
            <Send className="w-4 h-4" />
          </button>
        )}
      </div>
    </motion.div>
  );
}
