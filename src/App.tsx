import React, { useState, useEffect } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { PhoneFrame } from './components/PhoneFrame';
import { ActiveCallScreen } from './components/ActiveCallScreen';
import { CallBanner } from './components/CallBanner';
import { IncomingFullScreenCall } from './components/IncomingFullScreenCall';
import { StoryOwnerView, Viewer } from './components/StoryOwnerView';
import { ChatsListScreen } from './components/ChatsListScreen';
import { ChatScreen } from './components/ChatScreen';
import { StoryViewerModal } from './components/StoryViewerModal';
import { AddStoryModal } from './components/AddStoryModal';

export type DemoState = 'chats-list' | 'chat-screen' | 'story-owner' | 'active' | 'ongoing-banner' | 'incoming-banner' | 'incoming-fullscreen';

export default function App() {
  const [activeTab, setActiveTab] = useState<DemoState>('chats-list');
  const [selectedFriendChat, setSelectedFriendChat] = useState<string>('Charles Cat');
  const [isCallActive, setIsCallActive] = useState<boolean>(true);
  const [timerSeconds, setTimerSeconds] = useState<number>(739);
  const [isMuted, setIsMuted] = useState<boolean>(false);
  const [isVideoOn, setIsVideoOn] = useState<boolean>(false);
  const [volume, setVolume] = useState<number>(75);
  const [showVolumeHud, setShowVolumeHud] = useState<boolean>(false);
  const volumeHudTimeoutRef = React.useRef<NodeJS.Timeout | null>(null);

  // Story States
  const [currentUser] = useState({
    name: 'abhljay',
    username: 'abhljay',
    avatar: '/avatar.png',
  });

  const [myStory, setMyStory] = useState<{
    mediaUrl: string;
    caption: string;
    timestamp: string;
    seen: boolean;
  } | null>({
    mediaUrl: '/assets/aistudio/Screenshot_2026-12-08-11-07-40-07_1c337646f29875672b5a61192b9010f9_41d23c71.jpg',
    caption: '@y.sujall 👾💪😊',
    timestamp: '34s',
    seen: false,
  });

  // Story Viewers and Activity state for Story Owner View
  const [viewers, setViewers] = useState<Viewer[]>([
    { id: '1', name: 'Charles Cat', username: 'charlescat', avatar: '/avatar.png', viewedAt: '25s ago', liked: true },
    { id: '2', name: 'Aarav Sharma', username: 'aarav', avatar: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150', viewedAt: '12s ago', liked: false },
    { id: '3', name: 'Priya Patel', username: 'priya_p', avatar: 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=150', viewedAt: 'Just now', liked: false },
  ]);

  const [friendsStories, setFriendsStories] = useState([
    {
      id: '1',
      name: 'Charles Cat',
      username: 'charlescat',
      avatar: '/avatar.png',
      stories: [
        {
          id: 's1',
          mediaUrl: 'https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=800',
          caption: 'Peaceful evening dusk 🍷',
          timestamp: '25s ago',
          seen: false,
        },
      ],
    },
    {
      id: '2',
      name: 'Aarav Sharma',
      username: 'aarav',
      avatar: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150',
      stories: [
        {
          id: 's2',
          mediaUrl: 'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=800',
          caption: 'Coding on rooftop 🚀',
          timestamp: '12m ago',
          seen: false,
        },
      ],
    },
  ]);

  const [activeStoryViewerAuthor, setActiveStoryViewerAuthor] = useState<any | null>(null);
  const [showAddStoryModal, setShowAddStoryModal] = useState<boolean>(false);

  // Toggle Like on Story Viewer or Activity sheet
  const handleToggleLikeViewer = (viewerId: string) => {
    setViewers(prev =>
      prev.map(v => (v.id === viewerId ? { ...v, liked: !v.liked } : v))
    );
  };

  const handleMarkSeen = (authorId: string) => {
    if (authorId === 'me' || authorId === currentUser.username) {
      setMyStory(prev => prev ? { ...prev, seen: true } : null);
    } else {
      setFriendsStories(prev =>
        prev.map(f => {
          if (f.id === authorId) {
            return {
              ...f,
              stories: f.stories.map(s => ({ ...s, seen: true })),
            };
          }
          return f;
        })
      );
    }
  };

  const handleAddStory = (mediaUrl: string, caption: string) => {
    setMyStory({
      mediaUrl,
      caption,
      timestamp: 'Just now',
      seen: false,
    });
  };

  const handleVolumeUp = () => {
    setVolume((prev) => Math.min(100, prev + 10));
    setShowVolumeHud(true);
    if (volumeHudTimeoutRef.current) clearTimeout(volumeHudTimeoutRef.current);
    volumeHudTimeoutRef.current = setTimeout(() => setShowVolumeHud(false), 1500);
  };

  const handleVolumeDown = () => {
    setVolume((prev) => Math.max(0, prev - 10));
    setShowVolumeHud(true);
    if (volumeHudTimeoutRef.current) clearTimeout(volumeHudTimeoutRef.current);
    volumeHudTimeoutRef.current = setTimeout(() => setShowVolumeHud(false), 1500);
  };

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      const key = e.key.toLowerCase();
      if (key.includes('volume')) {
        e.preventDefault();
        if (key.includes('up')) handleVolumeUp();
        else handleVolumeDown();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
      if (volumeHudTimeoutRef.current) clearTimeout(volumeHudTimeoutRef.current);
    };
  }, []);

  return (
    <div className="min-h-screen bg-[#0E131F] text-white flex flex-col items-center justify-start py-8 px-4 font-[-apple-system,BlinkMacSystemFont,'SF_Pro_Display','SF_Pro_Text','SF_Pro','Inter',sans-serif]">
      {/* Header Info & Switcher Bar */}
      <header className="w-full max-w-2xl flex flex-col items-center mb-6">
        <div className="flex items-center space-x-2 mb-2">
          <span className="w-2.5 h-2.5 rounded-full bg-[#19D3F0] animate-pulse" />
          <h1 className="text-xl font-bold tracking-tight text-white/95">
            Mio Couple Chat & Stories
          </h1>
          <span className="text-xs px-2 py-0.5 rounded-full bg-white/10 text-white/70 font-medium">
            Story Activity & Likes Sync
          </span>
        </div>
        <p className="text-sm text-white/50 text-center mb-5">
          Story views and likes are fully connected. When someone views or likes your story, it updates instantly in your Story Activity sheet!
        </p>

        {/* Buttons to Switch Between States */}
        <div className="bg-[#1C2333] p-1.5 rounded-2xl flex flex-wrap items-center justify-center gap-1.5 border border-white/10 shadow-lg">
          <button
            type="button"
            onClick={() => setActiveTab('chats-list')}
            className={`px-3 py-2 rounded-xl text-xs sm:text-sm font-semibold transition-all duration-150 cursor-pointer ${
              activeTab === 'chats-list'
                ? 'bg-[#E0245E] text-white shadow-md'
                : 'text-white/70 hover:text-white hover:bg-white/5'
            }`}
          >
            💬 Chats & Stories List
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('story-owner')}
            className={`px-3 py-2 rounded-xl text-xs sm:text-sm font-semibold transition-all duration-150 cursor-pointer ${
              activeTab === 'story-owner'
                ? 'bg-[#E0245E] text-white shadow-md'
                : 'text-white/70 hover:text-white hover:bg-white/5'
            }`}
          >
            ⭐ Story Owner View (Check Activity)
          </button>

          <button
            type="button"
            onClick={() => {
              setActiveTab('active');
              setIsCallActive(true);
            }}
            className={`px-3 py-2 rounded-xl text-xs sm:text-sm font-semibold transition-all duration-150 cursor-pointer ${
              activeTab === 'active'
                ? 'bg-[#2A75E6] text-white shadow-md'
                : 'text-white/70 hover:text-white hover:bg-white/5'
            }`}
          >
            📞 Active Call
          </button>
        </div>
      </header>

      {/* Interactive Phone Frame (390 x 844) */}
      <main className="flex flex-col items-center">
        <PhoneFrame 
          showNotch={activeTab !== 'active' && activeTab !== 'incoming-fullscreen' && activeTab !== 'story-owner'}
          notchTime="7:26"
          volume={volume}
          showVolumeHud={showVolumeHud}
          onVolumeUp={handleVolumeUp}
          onVolumeDown={handleVolumeDown}
        >
          {/* Active Story Viewer Modal overlay */}
          <AnimatePresence>
            {activeStoryViewerAuthor && (
              <StoryViewerModal
                author={activeStoryViewerAuthor}
                onClose={() => setActiveStoryViewerAuthor(null)}
                onMarkSeen={handleMarkSeen}
              />
            )}
          </AnimatePresence>

          {/* Add Story Modal */}
          <AnimatePresence>
            {showAddStoryModal && (
              <AddStoryModal
                onClose={() => setShowAddStoryModal(false)}
                onAddStory={handleAddStory}
              />
            )}
          </AnimatePresence>

          <AnimatePresence mode="wait">
            <motion.div
              key={activeTab}
              initial={{ opacity: 0, x: activeTab === 'chat-screen' ? 35 : activeTab === 'story-owner' ? -35 : 20 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: activeTab === 'chats-list' ? 35 : -35 }}
              transition={{ type: 'spring', stiffness: 550, damping: 35 }}
              className="w-full h-full flex flex-col overflow-hidden"
            >
              {activeTab === 'chats-list' && (
                <ChatsListScreen
                  currentUser={currentUser}
                  myStory={myStory}
                  friendsStories={friendsStories}
                  onOpenMyStory={() => {
                    if (myStory) {
                      setActiveStoryViewerAuthor({
                        id: 'me',
                        name: currentUser.name,
                        username: currentUser.username,
                        avatar: currentUser.avatar,
                        stories: [
                          {
                            id: 'my-story-1',
                            mediaUrl: myStory.mediaUrl,
                            caption: myStory.caption,
                            timestamp: myStory.timestamp,
                            seen: myStory.seen,
                          },
                        ],
                      });
                    } else {
                      setShowAddStoryModal(true);
                    }
                  }}
                  onOpenAddStory={() => setShowAddStoryModal(true)}
                  onOpenFriendStory={(friendId) => {
                    const friend = friendsStories.find(f => f.id === friendId);
                    if (friend) {
                      setActiveStoryViewerAuthor(friend);
                    }
                  }}
                  onOpenChat={(friendName) => {
                    setSelectedFriendChat(friendName);
                    setActiveTab('chat-screen');
                  }}
                />
              )}

              {activeTab === 'chat-screen' && (
                <ChatScreen
                  friendName={selectedFriendChat}
                  friendAvatar={
                    friendsStories.find(f => f.name === selectedFriendChat)?.avatar ||
                    'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150'
                  }
                  hasStory={
                    friendsStories.find(f => f.name === selectedFriendChat)?.stories.some(s => !s.seen) || false
                  }
                  onBack={() => setActiveTab('chats-list')}
                  onOpenStory={() => {
                    const friend = friendsStories.find(f => f.name === selectedFriendChat);
                    if (friend) {
                      setActiveStoryViewerAuthor(friend);
                    } else {
                      alert("No active story for this user.");
                    }
                  }}
                  onStartCall={() => setActiveTab('active')}
                />
              )}

              {activeTab === 'story-owner' && (
                <StoryOwnerView
                  viewers={viewers}
                  onToggleLike={handleToggleLikeViewer}
                  myStoryMedia={myStory?.mediaUrl}
                  myStoryCaption={myStory?.caption}
                />
              )}

              {activeTab === 'active' && (
                <ActiveCallScreen
                  name="Ervin Smith"
                  timerSeconds={timerSeconds}
                  isMuted={isMuted}
                  onToggleMute={() => setIsMuted((prev) => !prev)}
                  onEndCall={() => setActiveTab('chats-list')}
                  onMinimize={() => setActiveTab('ongoing-banner')}
                />
              )}
            </motion.div>
          </AnimatePresence>
        </PhoneFrame>

        {/* Quick Tips */}
        <div className="mt-4 flex flex-wrap items-center justify-center gap-3 text-xs text-white/40">
          <span>• Check Story Owner Activity sheet to see real-time views & likes</span>
          <span>• Liking a story in viewer / activity updates instantly</span>
        </div>
      </main>
    </div>
  );
}
