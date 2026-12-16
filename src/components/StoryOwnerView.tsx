import React, { useState, useEffect } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { 
  Users, 
  Send, 
  AtSign, 
  MoreVertical, 
  Clock, 
  Trash2, 
  Archive, 
  Download, 
  Share2, 
  Settings, 
  MessageSquareOff, 
  MessageSquare,
  X,
  Heart,
  Check,
  ChevronRight,
  Sparkles,
  Eye,
  TrendingUp,
  User,
  Lock,
  Bell,
  Globe,
  Info,
  Calendar,
  HelpCircle,
  ArrowLeft
} from 'lucide-react';

export interface Viewer {
  id: string;
  name: string;
  username: string;
  avatar: string;
  viewedAt: string;
  liked: boolean;
}

interface StoryOwnerViewProps {
  viewers?: Viewer[];
  onToggleLike?: (viewerId: string) => void;
  myStoryMedia?: string;
  myStoryCaption?: string;
}

export function StoryOwnerView({
  viewers = [
    { id: '1', name: 'Charles Cat', username: 'charlescat', avatar: '/avatar.png', viewedAt: '25s ago', liked: true },
    { id: '2', name: 'Aarav Sharma', username: 'aarav', avatar: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150', viewedAt: '12s ago', liked: false },
    { id: '3', name: 'Priya Patel', username: 'priya_p', avatar: 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=150', viewedAt: 'Just now', liked: true },
  ],
  onToggleLike,
  myStoryMedia = '/assets/aistudio/Screenshot_2026-12-08-11-07-40-07_1c337646f29875672b5a61192b9010f9_41d23c71.jpg',
  myStoryCaption = '@y.sujall 👾💪😊',
}: StoryOwnerViewProps) {
  // Creation timestamp set 34 seconds ago for dynamic elapsed time
  const [createdAt] = useState<number>(() => Date.now() - 34 * 1000);
  const [elapsedTime, setElapsedTime] = useState<string>('34s');
  
  // Sheet visibility states
  const [showMoreSheet, setShowMoreSheet] = useState<boolean>(false);
  const [showActivitySheet, setShowActivitySheet] = useState<boolean>(false);
  const [showSendSheet, setShowSendSheet] = useState<boolean>(false);
  const [showMentionSheet, setShowMentionSheet] = useState<boolean>(false);
  const [showSettingsModal, setShowSettingsModal] = useState<boolean>(false);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState<boolean>(false);
  
  // Story toggles & data
  const [isCommentingEnabled, setIsCommentingEnabled] = useState<boolean>(true);
  const [isDeleted, setIsDeleted] = useState<boolean>(false);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  // Selected recipient for Send / Mention
  const [selectedRecipient, setSelectedRecipient] = useState<string>('Charles Cat');
  const [mentionInput, setMentionInput] = useState<string>('@y.sujall');

  // Update elapsed time every second
  useEffect(() => {
    const timer = setInterval(() => {
      const diffSecs = Math.floor((Date.now() - createdAt) / 1000);
      if (diffSecs < 60) {
        setElapsedTime(`${diffSecs}s`);
      } else if (diffSecs < 3600) {
        setElapsedTime(`${Math.floor(diffSecs / 60)}m`);
      } else {
        setElapsedTime(`${Math.floor(diffSecs / 3600)}h`);
      }
    }, 1000);
    return () => clearInterval(timer);
  }, [createdAt]);

  // Helper toast notification
  const triggerToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 2500);
  };

  const handleDeleteStory = () => {
    setShowDeleteConfirm(false);
    setShowMoreSheet(false);
    setIsDeleted(true);
    triggerToast('Story deleted successfully');
  };

  const handleArchiveOnDevice = () => {
    setShowMoreSheet(false);
    triggerToast('Story archived locally on device');
  };

  const handleSaveMedia = () => {
    setShowMoreSheet(false);
    triggerToast('Story saved to device gallery');
  };

  const handleShareStory = () => {
    setShowMoreSheet(false);
    triggerToast('Story link copied to clipboard');
  };

  const handleToggleCommenting = () => {
    setIsCommentingEnabled(prev => !prev);
    setShowMoreSheet(false);
    triggerToast(isCommentingEnabled ? 'Commenting turned off for this story' : 'Commenting turned on');
  };

  if (isDeleted) {
    return (
      <div className="w-full h-full bg-[#14060C] text-[#F8E8EE] flex flex-col items-center justify-center p-6 text-center">
        <div className="w-16 h-16 rounded-full bg-[#2B0F1E] flex items-center justify-center text-[#E0245E] mb-4 shadow-lg border border-[#E0245E]/20">
          <Trash2 className="w-8 h-8" />
        </div>
        <h3 className="text-lg font-semibold mb-1">Story Deleted</h3>
        <p className="text-xs text-[#B89AA6] mb-6">This story has been permanently removed from your profile.</p>
        <button
          onClick={() => setIsDeleted(false)}
          className="px-5 py-2.5 rounded-xl bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white text-xs font-semibold shadow-md active:scale-95 transition-transform"
        >
          Restore Demo Story
        </button>
      </div>
    );
  }

  return (
    <div className="relative w-full h-full bg-[#14060C] text-[#F8E8EE] overflow-hidden flex flex-col justify-between font-[-apple-system,BlinkMacSystemFont,'SF_Pro_Display','SF_Pro_Text','SF_Pro','Inter',sans-serif]">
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

      {/* Story Media Background & Content */}
      <div className="absolute inset-0 z-0 flex flex-col">
        {/* Story Photo */}
        <div className="relative flex-1 bg-[#1E0A14] overflow-hidden">
          <img
            src={myStoryMedia}
            alt="Story content"
            className="w-full h-full object-cover filter brightness-95"
            onError={(e) => {
              (e.currentTarget as HTMLImageElement).src = 'https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=800';
            }}
          />
          <div className="absolute inset-0 bg-gradient-to-b from-black/60 via-transparent to-black/80 pointer-events-none" />

          {/* Top Story Progress Bar */}
          <div className="absolute top-2 left-3 right-3 z-20 flex space-x-1">
            <div className="h-0.5 flex-1 bg-white/80 rounded-full overflow-hidden">
              <div className="h-full bg-[#E0245E] w-full animate-pulse" />
            </div>
          </div>

          {/* Author Header */}
          <div className="absolute top-5 left-4 right-4 z-20 flex items-center">
            <div className="flex items-center space-x-2.5">
              <div className="relative">
                <img
                  src="/avatar.png"
                  alt="abhljay"
                  className="w-9 h-9 rounded-full object-cover border border-white/20"
                />
                <div className="absolute -bottom-1 -right-1 w-4 h-4 rounded-full bg-[#E0245E] flex items-center justify-center text-[10px] text-white font-bold border border-[#14060C]">
                  +
                </div>
              </div>
              <div>
                <div className="flex items-center space-x-1.5">
                  <span className="text-xs font-semibold text-white tracking-tight">abhljay</span>
                  <span className="text-[11px] text-white/70 font-normal">{elapsedTime}</span>
                </div>
                <span className="text-[10px] text-[#FF8FA9] font-medium tracking-tight">AI-generated profile</span>
              </div>
            </div>
          </div>

          {/* Overlay Tag on Story Image matching reference */}
          <div className="absolute bottom-28 left-6 z-20 flex items-center space-x-2 bg-black/40 backdrop-blur-md px-3 py-1.5 rounded-full border border-white/10">
            <span className="text-xs font-semibold text-white">{myStoryCaption}</span>
          </div>
        </div>
      </div>

      {/* Bottom Area: Input hint & Owner Action Bar matching Instagram UI */}
      <div className="relative z-30 mt-auto flex flex-col bg-[#14060C]/95 backdrop-blur-xl pt-3 pb-2 px-3 border-t border-white/10 shadow-2xl">
        <div className="mx-1 mb-3 px-4 py-2.5 rounded-full bg-white/10 backdrop-blur-md border border-white/10 text-white/60 text-xs flex items-center justify-between">
          <span>Say something...</span>
          {!isCommentingEnabled && (
            <span className="text-[10px] text-[#FF8FA9] bg-[#FF8FA9]/10 px-2 py-0.5 rounded-full">
              Comments off
            </span>
          )}
        </div>

        {/* 6-Item Owner Action Bar */}
        <div className="flex items-center justify-between px-1 py-1 overflow-x-auto space-x-1">
          <button
            onClick={() => setShowActivitySheet(true)}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <div className="relative">
              <Eye className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
              {viewers.filter(v => v.liked).length > 0 && (
                <span className="absolute -top-1 -right-2 w-3.5 h-3.5 rounded-full bg-[#E0245E] text-[9px] font-bold text-white flex items-center justify-center">
                  {viewers.filter(v => v.liked).length}
                </span>
              )}
            </div>
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">Activity</span>
          </button>

          <button
            onClick={() => triggerToast('Share to external apps')}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <Share2 className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">Share on...</span>
          </button>

          <button
            onClick={() => triggerToast('Boost story feature')}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <TrendingUp className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">Boost</span>
          </button>

          <button
            onClick={() => setShowSendSheet(true)}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <Send className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">Send</span>
          </button>

          <button
            onClick={() => setShowMentionSheet(true)}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <AtSign className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">Mention</span>
          </button>

          <button
            onClick={() => setShowMoreSheet(true)}
            className="flex flex-col items-center justify-center py-1.5 px-2 rounded-xl hover:bg-white/5 active:scale-95 transition-all cursor-pointer group shrink-0 w-[58px]"
          >
            <MoreVertical className="w-5 h-5 text-white/90 group-hover:text-[#FF8FA9] mb-1 transition-colors" />
            <span className="text-[10px] font-medium text-white/90 group-hover:text-white truncate w-full text-center">More</span>
          </button>
        </div>

        <div className="w-full pt-2 pb-1 flex justify-center">
          <div className="w-[134px] h-[4px] bg-white/70 rounded-full" />
        </div>
      </div>

      {/* MORE SHEET */}
      <AnimatePresence>
        {showMoreSheet && (
          <>
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setShowMoreSheet(false)}
              className="absolute inset-0 z-40 bg-black/70 backdrop-blur-sm"
            />
            <motion.div
              initial={{ y: '100%' }}
              animate={{ y: 0 }}
              exit={{ y: '100%' }}
              transition={{ type: 'spring', damping: 25, stiffness: 250 }}
              className="absolute bottom-0 left-0 right-0 z-50 bg-[#1E0A14] border-t border-[#FF8FA9]/20 rounded-t-3xl p-5 shadow-2xl max-h-[85vh] flex flex-col"
            >
              <div className="w-10 h-1 bg-white/30 rounded-full mx-auto mb-4" />
              <div className="flex items-center space-x-3 px-3 py-3 rounded-2xl bg-[#2B0F1E]/80 border border-white/5 mb-4">
                <div className="w-9 h-9 rounded-full bg-[#E0245E]/15 flex items-center justify-center text-[#FF8FA9]">
                  <Clock className="w-5 h-5" />
                </div>
                <div className="flex flex-col">
                  <span className="text-xs font-semibold text-white">Story Active Age</span>
                  <span className="text-[11px] text-[#B89AA6]">Uploaded {elapsedTime} ago • Live on profile</span>
                </div>
              </div>

              <div className="flex flex-col space-y-1 overflow-y-auto pr-1">
                <button
                  onClick={() => setShowDeleteConfirm(true)}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  <Trash2 className="w-5 h-5 text-[#FF6B35] group-hover:scale-105 transition-transform" />
                  <span className="text-sm font-medium text-[#FF6B35]">Delete</span>
                </button>
                <button
                  onClick={handleArchiveOnDevice}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  <Archive className="w-5 h-5 text-[#F8E8EE]/80 group-hover:text-white transition-colors" />
                  <span className="text-sm font-medium text-[#F8E8EE]">Archive (On Device)</span>
                </button>
                <button
                  onClick={handleSaveMedia}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  <Download className="w-5 h-5 text-[#F8E8EE]/80 group-hover:text-white transition-colors" />
                  <span className="text-sm font-medium text-[#F8E8EE]">Save</span>
                </button>
                <button
                  onClick={handleShareStory}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  <Share2 className="w-5 h-5 text-[#F8E8EE]/80 group-hover:text-white transition-colors" />
                  <span className="text-sm font-medium text-[#F8E8EE]">Share</span>
                </button>
                <button
                  onClick={() => {
                    setShowMoreSheet(false);
                    setShowSettingsModal(true);
                  }}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  <Settings className="w-5 h-5 text-[#F8E8EE]/80 group-hover:text-white transition-colors" />
                  <span className="text-sm font-medium text-[#F8E8EE]">Go to story settings</span>
                </button>
                <button
                  onClick={handleToggleCommenting}
                  className="flex items-center space-x-3.5 px-3.5 py-3 rounded-xl hover:bg-white/5 active:bg-white/10 transition-colors text-left cursor-pointer group"
                >
                  {isCommentingEnabled ? (
                    <MessageSquareOff className="w-5 h-5 text-[#F8E8EE]/80 group-hover:text-white transition-colors" />
                  ) : (
                    <MessageSquare className="w-5 h-5 text-[#FF8FA9] group-hover:text-white transition-colors" />
                  )}
                  <span className="text-sm font-medium text-[#F8E8EE]">
                    {isCommentingEnabled ? 'Turn off commenting' : 'Turn on commenting'}
                  </span>
                </button>
              </div>

              <button
                onClick={() => setShowMoreSheet(false)}
                className="mt-4 w-full py-3 rounded-xl bg-[#2B0F1E] hover:bg-[#3A1529] text-white/90 text-xs font-semibold border border-white/10 active:scale-98 transition-transform"
              >
                Cancel
              </button>
            </motion.div>
          </>
        )}
      </AnimatePresence>

      {/* Delete Confirm */}
      <AnimatePresence>
        {showDeleteConfirm && (
          <div className="absolute inset-0 z-50 bg-black/80 backdrop-blur-md flex items-center justify-center p-6">
            <div className="bg-[#1E0A14] border border-[#FF6B35]/30 rounded-2xl p-5 w-full max-w-xs shadow-2xl text-center">
              <div className="w-12 h-12 rounded-full bg-[#FF6B35]/15 text-[#FF6B35] flex items-center justify-center mx-auto mb-3">
                <Trash2 className="w-6 h-6" />
              </div>
              <h4 className="text-base font-semibold text-white mb-1">Delete Story?</h4>
              <p className="text-xs text-[#B89AA6] mb-5">This story will be permanently removed.</p>
              <div className="grid grid-cols-2 gap-2">
                <button onClick={() => setShowDeleteConfirm(false)} className="py-2.5 rounded-xl bg-[#2B0F1E] text-white/80 text-xs font-medium">Cancel</button>
                <button onClick={handleDeleteStory} className="py-2.5 rounded-xl bg-[#FF6B35] text-white text-xs font-semibold">Delete</button>
              </div>
            </div>
          </div>
        )}
      </AnimatePresence>

      {/* Activity / Viewers Sheet */}
      <AnimatePresence>
        {showActivitySheet && (
          <>
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setShowActivitySheet(false)}
              className="absolute inset-0 z-40 bg-black/70 backdrop-blur-sm"
            />
            <motion.div
              initial={{ y: '100%' }}
              animate={{ y: 0 }}
              exit={{ y: '100%' }}
              transition={{ type: 'spring', damping: 25, stiffness: 250 }}
              className="absolute bottom-0 left-0 right-0 z-50 bg-[#1E0A14] border-t border-[#FF8FA9]/20 rounded-t-3xl p-5 shadow-2xl max-h-[75vh] flex flex-col"
            >
              <div className="w-10 h-1 bg-white/30 rounded-full mx-auto mb-4" />
              <div className="flex items-center justify-between mb-4">
                <div className="flex items-center space-x-2">
                  <Users className="w-5 h-5 text-[#FF8FA9]" />
                  <h3 className="text-sm font-semibold text-white">Story Activity ({viewers.length} Viewers)</h3>
                </div>
                <button onClick={() => setShowActivitySheet(false)} className="text-white/50 hover:text-white">
                  <X className="w-5 h-5" />
                </button>
              </div>

              <div className="flex-1 overflow-y-auto space-y-3 pr-1">
                {viewers.map((viewer) => (
                  <div key={viewer.id} className="flex items-center justify-between p-2.5 rounded-xl bg-[#2B0F1E]/50 border border-white/5">
                    <div className="flex items-center space-x-3">
                      <img src={viewer.avatar} alt={viewer.name} className="w-10 h-10 rounded-full object-cover border border-white/10" />
                      <div>
                        <div className="text-xs font-semibold text-white">{viewer.name}</div>
                        <div className="text-[10px] text-[#B89AA6]">@{viewer.username} • {viewer.viewedAt}</div>
                      </div>
                    </div>
                    <div className="flex items-center space-x-2">
                      <button
                        onClick={() => {
                          if (onToggleLike) onToggleLike(viewer.id);
                        }}
                        className={`p-2 rounded-full transition-colors ${
                          viewer.liked ? 'text-[#E0245E] bg-[#E0245E]/10' : 'text-white/40 hover:text-white bg-white/5'
                        }`}
                        title="Toggle like"
                      >
                        <Heart className={`w-4 h-4 ${viewer.liked ? 'fill-current' : ''}`} />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </motion.div>
          </>
        )}
      </AnimatePresence>

      {/* Send Recipient Picker Sheet */}
      <AnimatePresence>
        {showSendSheet && (
          <>
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setShowSendSheet(false)}
              className="absolute inset-0 z-40 bg-black/70 backdrop-blur-sm"
            />
            <motion.div
              initial={{ y: '100%' }}
              animate={{ y: 0 }}
              exit={{ y: '100%' }}
              transition={{ type: 'spring', damping: 25, stiffness: 250 }}
              className="absolute bottom-0 left-0 right-0 z-50 bg-[#1E0A14] border-t border-[#FF8FA9]/20 rounded-t-3xl p-5 shadow-2xl max-h-[75vh] flex flex-col"
            >
              <div className="w-10 h-1 bg-white/30 rounded-full mx-auto mb-4" />
              <div className="flex items-center justify-between mb-4">
                <div className="flex items-center space-x-2">
                  <Send className="w-5 h-5 text-[#FF8FA9]" />
                  <h3 className="text-sm font-semibold text-white">Send Story to Chat</h3>
                </div>
                <button onClick={() => setShowSendSheet(false)} className="text-white/50 hover:text-white">
                  <X className="w-5 h-5" />
                </button>
              </div>

              <div className="space-y-2 mb-4">
                {['Charles Cat', 'Aarav Sharma', 'Priya Patel', 'Mio Couple Chat'].map((name) => (
                  <div
                    key={name}
                    onClick={() => setSelectedRecipient(name)}
                    className={`flex items-center justify-between p-3 rounded-xl border cursor-pointer transition-colors ${
                      selectedRecipient === name ? 'bg-[#E0245E]/20 border-[#E0245E]' : 'bg-[#2B0F1E]/50 border-white/5 hover:bg-white/5'
                    }`}
                  >
                    <div className="flex items-center space-x-3">
                      <div className="w-9 h-9 rounded-full bg-[#E0245E]/30 flex items-center justify-center text-white text-xs font-bold">
                        {name.charAt(0)}
                      </div>
                      <span className="text-xs font-semibold text-white">{name}</span>
                    </div>
                    {selectedRecipient === name && <Check className="w-4 h-4 text-[#FF8FA9]" />}
                  </div>
                ))}
              </div>

              <button
                onClick={() => {
                  setShowSendSheet(false);
                  triggerToast(`Story sent to ${selectedRecipient}!`);
                }}
                className="w-full py-3 rounded-xl bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white text-xs font-semibold shadow-md active:scale-98 transition-transform"
              >
                Send Now
              </button>
            </motion.div>
          </>
        )}
      </AnimatePresence>

      {/* Mention Sheet */}
      <AnimatePresence>
        {showMentionSheet && (
          <>
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setShowMentionSheet(false)}
              className="absolute inset-0 z-40 bg-black/70 backdrop-blur-sm"
            />
            <motion.div
              initial={{ y: '100%' }}
              animate={{ y: 0 }}
              exit={{ y: '100%' }}
              transition={{ type: 'spring', damping: 25, stiffness: 250 }}
              className="absolute bottom-0 left-0 right-0 z-50 bg-[#1E0A14] border-t border-[#FF8FA9]/20 rounded-t-3xl p-5 shadow-2xl max-h-[75vh] flex flex-col"
            >
              <div className="w-10 h-1 bg-white/30 rounded-full mx-auto mb-4" />
              <div className="flex items-center justify-between mb-4">
                <div className="flex items-center space-x-2">
                  <AtSign className="w-5 h-5 text-[#FF8FA9]" />
                  <h3 className="text-sm font-semibold text-white">Mention User in Story</h3>
                </div>
                <button onClick={() => setShowMentionSheet(false)} className="text-white/50 hover:text-white">
                  <X className="w-5 h-5" />
                </button>
              </div>

              <div className="mb-4">
                <label className="block text-[11px] font-medium text-[#FF8FA9] mb-1.5">Username / Handle</label>
                <input
                  type="text"
                  value={mentionInput}
                  onChange={(e) => setMentionInput(e.target.value)}
                  className="w-full px-3.5 py-2.5 rounded-xl bg-[#2B0F1E] border border-white/10 text-white text-xs focus:outline-none focus:border-[#E0245E]"
                  placeholder="@username"
                />
              </div>

              <button
                onClick={() => {
                  setShowMentionSheet(false);
                  triggerToast(`Mention ${mentionInput} posted & notified in chat!`);
                }}
                className="w-full py-3 rounded-xl bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white text-xs font-semibold shadow-md active:scale-98 transition-transform"
              >
                Post Mention to Story
              </button>
            </motion.div>
          </>
        )}
      </AnimatePresence>

      {/* Settings Screen */}
      <AnimatePresence>
        {showSettingsModal && (
          <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 20 }}
            className="absolute inset-0 z-50 bg-[#14060C] text-[#F8E8EE] flex flex-col overflow-hidden"
          >
            {/* Top Header */}
            <div className="pt-4 pb-3 px-4 bg-[#1E0A14] border-b border-white/10 flex items-center justify-between">
              <button onClick={() => setShowSettingsModal(false)} className="text-white/70 hover:text-white p-1">
                <ArrowLeft className="w-5 h-5" />
              </button>
              <h2 className="text-base font-bold tracking-tight text-white">Settings</h2>
              <div className="w-7" />
            </div>

            {/* Scrollable Content */}
            <div className="flex-1 overflow-y-auto p-4 space-y-5">
              {/* Profile Card */}
              <div className="bg-[#1E0A14] border border-white/10 rounded-2xl p-4 flex items-center space-x-3.5 shadow-sm">
                <div className="w-14 h-14 rounded-full overflow-hidden bg-[#2B0F1E] border border-white/15 shrink-0">
                  <img src="/avatar.png" alt="Profile Avatar" className="w-full h-full object-cover" />
                </div>
                <div className="flex flex-col">
                  <span className="text-sm font-semibold text-white">abhljay</span>
                  <span className="text-xs text-[#B89AA6]">abhijayyadav37@gmail.com</span>
                </div>
              </div>

              {/* Account Section */}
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
                  <div onClick={() => triggerToast("Language setting")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                    <div className="flex items-center space-x-3">
                      <Globe className="w-4 h-4 text-[#FF8FA9]" />
                      <span className="text-xs font-medium text-white">Language</span>
                    </div>
                    <div className="flex items-center space-x-1.5">
                      <span className="text-xs text-[#B89AA6]">English</span>
                      <ChevronRight className="w-4 h-4 text-white/40" />
                    </div>
                  </div>
                </div>
              </div>

              {/* Preferences Section */}
              <div className="space-y-2">
                <span className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider px-1">Preferences</span>
                <div className="bg-[#1E0A14] border border-white/10 rounded-2xl overflow-hidden divide-y divide-white/5">
                  <div onClick={() => triggerToast("About Us opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                    <div className="flex items-center space-x-3">
                      <Info className="w-4 h-4 text-[#FF8FA9]" />
                      <span className="text-xs font-medium text-white">About Us</span>
                    </div>
                    <ChevronRight className="w-4 h-4 text-white/40" />
                  </div>
                  <div onClick={() => triggerToast("Appointments opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                    <div className="flex items-center space-x-3">
                      <Calendar className="w-4 h-4 text-[#FF8FA9]" />
                      <span className="text-xs font-medium text-white">Appointments</span>
                    </div>
                    <ChevronRight className="w-4 h-4 text-white/40" />
                  </div>
                </div>
              </div>

              {/* Support Section */}
              <div className="space-y-2">
                <span className="text-[11px] font-semibold text-[#B89AA6] uppercase tracking-wider px-1">Support</span>
                <div className="bg-[#1E0A14] border border-white/10 rounded-2xl overflow-hidden">
                  <div onClick={() => triggerToast("Help Center opened")} className="flex items-center justify-between p-3.5 hover:bg-[#2B0F1E]/50 cursor-pointer transition-colors">
                    <div className="flex items-center space-x-3">
                      <HelpCircle className="w-4 h-4 text-[#FF8FA9]" />
                      <span className="text-xs font-medium text-white">Help Center</span>
                    </div>
                    <ChevronRight className="w-4 h-4 text-white/40" />
                  </div>
                </div>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}
