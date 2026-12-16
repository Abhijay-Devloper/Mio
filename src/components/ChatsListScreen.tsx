import React, { useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { StoryRing } from './StoryRing';
import { 
  Search, 
  Heart, 
  Shield, 
  Plus, 
  MessageCircle, 
  Phone, 
  Video,
  Sparkles,
  Home,
  Compass,
  Grid,
  User,
  ArrowLeft,
  Lock,
  Bell,
  Globe,
  Info,
  Calendar,
  HelpCircle,
  ChevronRight
} from 'lucide-react';

interface ChatsListScreenProps {
  currentUser: { name: string; username: string; avatar: string };
  myStory: { mediaUrl: string; caption: string; timestamp: string; seen: boolean } | null;
  friendsStories: Array<{
    id: string;
    name: string;
    username: string;
    avatar: string;
    stories: Array<{ id: string; mediaUrl: string; caption?: string; timestamp: string; seen: boolean }>;
  }>;
  onOpenMyStory: () => void;
  onOpenAddStory: () => void;
  onOpenFriendStory: (friendId: string) => void;
  onOpenChat: (friendName: string) => void;
}

export function ChatsListScreen({
  currentUser,
  myStory,
  friendsStories,
  onOpenMyStory,
  onOpenAddStory,
  onOpenFriendStory,
  onOpenChat,
}: ChatsListScreenProps) {
  const [searchQuery, setSearchQuery] = useState('');
  const [activeTabIdx, setActiveTabIdx] = useState(0); // 0: Chat, 1: Search, 2: Calls, 3: Profile
  const [prevTabIdx, setPrevTabIdx] = useState(0);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  const triggerToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 2500);
  };

  const handleTabChange = (newIdx: number) => {
    setPrevTabIdx(activeTabIdx);
    setActiveTabIdx(newIdx);
  };

  const chats = [
    { id: '1', name: 'Charles Cat', relationship: 'My MIP (Most Important Person)', lastMessage: 'Thinking of you ❤️', time: '12:18 PM', unread: 0, avatar: '/avatar.png', hasStory: true },
    { id: '2', name: 'Aarav Sharma', relationship: 'Best Friend', lastMessage: 'See you tomorrow!', time: '11:45 AM', unread: 2, avatar: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150', hasStory: true },
    { id: '3', name: 'Priya Patel', relationship: 'Colleague', lastMessage: 'Sent the file attachments.', time: 'Yesterday', unread: 0, avatar: 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=150', hasStory: false },
  ];

  const recentCalls = [
    { id: 'c1', name: 'Charles Cat', type: 'Voice Call', time: 'Today, 2:15 PM', duration: '14 mins', missed: false, avatar: '/avatar.png' },
    { id: 'c2', name: 'Aarav Sharma', type: 'Video Call', time: 'Yesterday, 8:30 PM', duration: '5 mins', missed: true, avatar: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150' },
  ];

  const filteredChats = chats.filter(c => c.name.toLowerCase().includes(searchQuery.toLowerCase()));
  const hasUnseenMyStory = myStory !== null && !myStory.seen;

  const direction = activeTabIdx > prevTabIdx ? 1 : -1;

  const slideVariants = {
    enter: (dir: number) => ({
      x: dir > 0 ? '100%': '-100%',
      opacity: 0,
    }),
    center: {
      x: 0,
      opacity: 1,
    },
    exit: (dir: number) => ({
      x: dir < 0 ? '100%' : '-100%',
      opacity: 0,
    }),
  };

  return (
    <div className="relative w-full h-full bg-[#14060C] text-[#F8E8EE] flex flex-col justify-between overflow-hidden">
      {/* Toast Notification */}
      <AnimatePresence>
        {toastMessage && (
          <motion.div
            initial={{ opacity: 0, y: -20, scale: 0.95 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -20, scale: 0.95 }}
            className="absolute top-14 left-1/2 -translate-x-1/2 z-50 bg-[#2B0F1E]/95 backdrop-blur-md border border-[#FF8FA9]/30 text-[#F8E8EE] px-4 py-2 rounded-full shadow-2xl flex items-center space-x-2 text-xs font-medium"
          >
            <Sparkles className="w-3.5 h-3.5 text-[#FF8FA9]" />
            <span>{toastMessage}</span>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Top Header */}
      <div className="pt-4 bg-[#14060C]/95 backdrop-blur-md border-b border-white/10 z-20">
        <div className="px-4">
          <div className="flex items-center justify-between mb-3">
            <div className="flex items-center space-x-2">
              <span className="w-2.5 h-2.5 rounded-full bg-[#E0245E] animate-pulse" />
              <h1 className="text-lg font-bold tracking-tight text-white">
                {activeTabIdx === 0 && 'Mio Chats'}
                {activeTabIdx === 1 && 'Explore & Search'}
                {activeTabIdx === 2 && 'Recent Calls'}
                {activeTabIdx === 3 && 'Profile & Settings'}
              </h1>
            </div>
            <div className="flex items-center space-x-2">
              <div className="w-8 h-8 rounded-full bg-[#2B0F1E] flex items-center justify-center text-[#FF8FA9] border border-white/10">
                <Heart className="w-4 h-4 fill-current" />
              </div>
            </div>
          </div>

          {/* Search Bar */}
          <div className="relative mb-3">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-[#B89AA6]" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search chats & stories..."
              className="w-full py-2 pl-9 pr-4 rounded-xl bg-[#1E0A14] border border-white/10 text-xs text-white placeholder-[#B89AA6] focus:outline-none focus:border-[#E0245E]"
            />
          </div>
        </div>

        {/* Stories Row - Edge to Edge (Visible on Chat tab) */}
        {activeTabIdx === 0 && (
          <div className="flex space-x-3.5 overflow-x-auto pb-2 px-4 scrollbar-none">
            {/* Your Story Circle */}
            <div className="flex flex-col items-center shrink-0">
              <StoryRing
                size={60}
                name="Your Story"
                avatarUrl={currentUser.avatar}
                hasUnseenStory={hasUnseenMyStory}
                isUserStory={true}
                onAddStory={onOpenAddStory}
                onClick={() => {
                  if (myStory) {
                    onOpenMyStory();
                  } else {
                    onOpenAddStory();
                  }
                }}
              />
            </div>

            {/* Friends Stories Circles */}
            {friendsStories.map((friend) => {
              const hasUnseen = friend.stories.some(s => !s.seen);
              return (
                <div key={friend.id} className="flex flex-col items-center shrink-0">
                  <StoryRing
                    size={60}
                    name={friend.name.split(' ')[0]}
                    avatarUrl={friend.avatar}
                    hasUnseenStory={hasUnseen}
                    onClick={() => onOpenFriendStory(friend.id)}
                  />
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* Horizontal Pager / Tab Slide Area */}
      <div className="flex-1 relative overflow-hidden">
        <AnimatePresence mode="wait" custom={direction}>
          <motion.div
            key={activeTabIdx}
            custom={direction}
            variants={slideVariants}
            initial="enter"
            animate="center"
            exit="exit"
            transition={{ type: 'spring', stiffness: 500, damping: 35 }}
            className="absolute inset-0 flex flex-col overflow-y-auto px-4 py-3 space-y-2"
          >
            {/* Tab 0: Chat List */}
            {activeTabIdx === 0 && (
              <>
                <div className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider mb-2">
                  Recent Conversations
                </div>

                {filteredChats.map((chat) => {
                  const friendObj = friendsStories.find(f => f.name === chat.name);
                  const friendHasUnseen = friendObj ? friendObj.stories.some(s => !s.seen) : false;

                  return (
                    <div
                      key={chat.id}
                      onClick={() => onOpenChat(chat.name)}
                      className="flex items-center justify-between p-3 rounded-2xl bg-[#1E0A14] hover:bg-[#2B0F1E] border border-white/5 active:scale-98 transition-all cursor-pointer group shadow-sm"
                    >
                      <div className="flex items-center space-x-3.5">
                        <div className="relative">
                          {friendHasUnseen ? (
                            <StoryRing
                              size={52}
                              name=""
                              avatarUrl={chat.avatar}
                              hasUnseenStory={true}
                              onClick={(e) => {
                                e.stopPropagation();
                                if (friendObj) onOpenFriendStory(friendObj.id);
                              }}
                            />
                          ) : (
                            <div className="w-[52px] h-[52px] rounded-full overflow-hidden bg-[#2B0F1E] border border-white/15">
                              <img src={chat.avatar} alt={chat.name} className="w-full h-full object-cover" />
                            </div>
                          )}
                        </div>

                        <div>
                          <div className="flex items-center space-x-2">
                            <span className="text-xs font-semibold text-white">{chat.name}</span>
                            {chat.relationship.includes('MIP') && (
                              <span className="text-[9px] px-1.5 py-0.5 rounded-full bg-[#E0245E]/20 text-[#FF8FA9] font-medium border border-[#E0245E]/30">
                                MIP 👑
                              </span>
                            )}
                          </div>
                          <p className="text-[11px] text-[#B89AA6] truncate max-w-[180px] mt-0.5">
                            {chat.lastMessage}
                          </p>
                        </div>
                      </div>

                      <div className="flex flex-col items-end space-y-1">
                        <span className="text-[10px] text-[#B89AA6]">{chat.time}</span>
                        {chat.unread > 0 ? (
                          <span className="w-5 h-5 rounded-full bg-[#E0245E] text-white text-[10px] font-bold flex items-center justify-center shadow-md">
                            {chat.unread}
                          </span>
                        ) : (
                          <span className="text-[10px] text-[#19D3F0]">✓✓</span>
                        )}
                      </div>
                    </div>
                  );
                })}
              </>
            )}

            {/* Tab 1: Search & Explore */}
            {activeTabIdx === 1 && (
              <div className="space-y-3">
                <div className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider mb-2">
                  Discover & Trending
                </div>
                {chats.map(chat => (
                  <div 
                    key={chat.id}
                    onClick={() => onOpenChat(chat.name)}
                    className="p-3 rounded-2xl bg-[#1E0A14] border border-white/10 flex items-center justify-between cursor-pointer hover:bg-[#2B0F1E]"
                  >
                    <div className="flex items-center space-x-3">
                      <img src={chat.avatar} alt={chat.name} className="w-10 h-10 rounded-full object-cover border border-white/10" />
                      <div>
                        <div className="text-xs font-semibold text-white">{chat.name}</div>
                        <div className="text-[10px] text-[#B89AA6]">{chat.relationship}</div>
                      </div>
                    </div>
                    <span className="text-[10px] px-2.5 py-1 rounded-full bg-[#E0245E]/20 text-[#FF8FA9] font-medium">Connect</span>
                  </div>
                ))}
              </div>
            )}

            {/* Tab 2: Calls History */}
            {activeTabIdx === 2 && (
              <div className="space-y-3">
                <div className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider mb-2">
                  Recent Calls
                </div>
                {recentCalls.map(call => (
                  <div 
                    key={call.id}
                    className="p-3 rounded-2xl bg-[#1E0A14] border border-white/10 flex items-center justify-between"
                  >
                    <div className="flex items-center space-x-3">
                      <img src={call.avatar} alt={call.name} className="w-10 h-10 rounded-full object-cover border border-white/10" />
                      <div>
                        <div className="text-xs font-semibold text-white">{call.name}</div>
                        <div className="text-[10px] text-[#B89AA6]">{call.type} • {call.time}</div>
                      </div>
                    </div>
                    <div className="flex items-center space-x-2">
                      <button onClick={() => triggerToast(`Calling ${call.name}...`)} className="w-8 h-8 rounded-full bg-[#E0245E]/20 text-[#FF8FA9] flex items-center justify-center hover:bg-[#E0245E]/30">
                        <Phone className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}

            {/* Tab 3: Profile & Settings */}
            {activeTabIdx === 3 && (
              <div className="space-y-4 pb-4">
                <div className="bg-[#1E0A14] border border-white/10 rounded-2xl p-4 flex items-center space-x-3.5 shadow-sm">
                  <div className="w-14 h-14 rounded-full overflow-hidden bg-[#2B0F1E] border border-white/15 shrink-0">
                    <img src={currentUser.avatar} alt="Profile Avatar" className="w-full h-full object-cover" />
                  </div>
                  <div className="flex flex-col">
                    <span className="text-sm font-semibold text-white">{currentUser.name}</span>
                    <span className="text-xs text-[#B89AA6]">abhijayyadav37@gmail.com</span>
                  </div>
                </div>

                <div className="space-y-2">
                  <span className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider px-1">Account</span>
                  <div className="bg-[#1E0A14] border border-white/10 rounded-2xl overflow-hidden divide-y divide-white/5">
                    <div onClick={() => triggerToast("Manage Profile opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                      <div className="flex items-center space-x-3">
                        <User className="w-4 h-4 text-[#FF8FA9]" />
                        <span className="text-xs font-medium text-white">Manage Profile</span>
                      </div>
                      <ChevronRight className="w-4 h-4 text-white/40" />
                    </div>
                    <div onClick={() => triggerToast("Password & Security opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                      <div className="flex items-center space-x-3">
                        <Lock className="w-4 h-4 text-[#FF8FA9]" />
                        <span className="text-xs font-medium text-white">Password & Security</span>
                      </div>
                      <ChevronRight className="w-4 h-4 text-white/40" />
                    </div>
                    <div onClick={() => triggerToast("Notifications opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                      <div className="flex items-center space-x-3">
                        <Bell className="w-4 h-4 text-[#FF8FA9]" />
                        <span className="text-xs font-medium text-white">Notifications</span>
                      </div>
                      <ChevronRight className="w-4 h-4 text-white/40" />
                    </div>
                  </div>
                </div>
              </div>
            )}
          </motion.div>
        </AnimatePresence>
      </div>

      {/* Bottom Floating Glass Capsule Tab Bar (Horizontal Pager Tabs) */}
      <div className="mx-3 mb-3 p-1.5 bg-black/40 backdrop-blur-xl border border-white/10 rounded-full flex items-center justify-around shadow-lg text-xs text-[#B89AA6] z-30">
        <button
          onClick={() => handleTabChange(0)}
          className={`px-4 py-2 rounded-full flex items-center space-x-1.5 transition-all text-xs font-medium cursor-pointer ${
            activeTabIdx === 0 ? 'text-[#FF8FA9] hover:text-white' : 'hover:text-white hover:bg-white/5'
          }`}
        >
          <MessageCircle className="w-4 h-4" />
          <span>Chat</span>
        </button>

        <button
          onClick={() => handleTabChange(1)}
          className={`px-4 py-2 rounded-full flex items-center space-x-1.5 transition-all text-xs font-medium cursor-pointer ${
            activeTabIdx === 1 ? 'text-[#FF8FA9] hover:text-white' : 'hover:text-white hover:bg-white/5'
          }`}
        >
          <Search className="w-4 h-4" />
          <span>Search</span>
        </button>

        <button
          onClick={() => handleTabChange(2)}
          className={`px-4 py-2 rounded-full flex items-center space-x-1.5 transition-all text-xs font-medium cursor-pointer ${
            activeTabIdx === 2 ? 'text-[#FF8FA9] hover:text-white' : 'hover:text-white hover:bg-white/5'
          }`}
        >
          <Phone className="w-4 h-4" />
          <span>Calls</span>
        </button>

        <button
          onClick={() => handleTabChange(3)}
          className={`px-4 py-2 rounded-full flex items-center space-x-1.5 transition-all text-xs font-medium cursor-pointer ${
            activeTabIdx === 3 ? 'text-[#FF8FA9] hover:text-white' : 'hover:text-white hover:bg-white/5'
          }`}
        >
          <User className="w-4 h-4" />
          <span>Profile</span>
        </button>
      </div>
    </div>
  );
}
