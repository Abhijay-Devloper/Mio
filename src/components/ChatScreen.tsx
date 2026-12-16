import React, { useState } from 'react';
import { StoryRing } from './StoryRing';
import { ArrowLeft, Send, Heart, Phone, Video, MoreVertical, Sparkles } from 'lucide-react';

interface ChatScreenProps {
  friendName: string;
  friendAvatar: string;
  hasStory: boolean;
  onBack: () => void;
  onOpenStory: () => void;
  onStartCall: () => void;
}

export function ChatScreen({
  friendName,
  friendAvatar,
  hasStory,
  onBack,
  onOpenStory,
  onStartCall,
}: ChatScreenProps) {
  const [messages, setMessages] = useState([
    { id: '1', sender: 'them', text: 'Hey gorgeous! Did you see my new story? 🌟', time: '12:15 PM' },
    { id: '2', sender: 'me', text: 'Yes! It looks so peaceful and stunning ❤️', time: '12:16 PM' },
    { id: '3', sender: 'them', text: 'Thinking of you ❤️', time: '12:18 PM' },
  ]);
  const [inputText, setInputText] = useState('');

  const handleSendMessage = () => {
    if (!inputText.trim()) return;
    setMessages((prev) => [
      ...prev,
      { id: Date.now().toString(), sender: 'me', text: inputText, time: 'Now' },
    ]);
    setInputText('');
  };

  return (
    <div className="w-full h-full bg-[#14060C] text-[#F8E8EE] flex flex-col justify-between overflow-hidden">
      {/* Top Header matching WhatsApp/Mio Chat Header */}
      <div className="pt-4 pb-3 px-3 bg-[#1E0A14] border-b border-white/10 flex items-center justify-between z-20 shadow-md">
        <div className="flex items-center space-x-3">
          <button onClick={onBack} className="text-white/70 hover:text-white p-1">
            <ArrowLeft className="w-5 h-5" />
          </button>

          {/* Profile Picture in Chat Header with Story Dot */}
          <div className="flex items-center space-x-2.5 cursor-pointer" onClick={onOpenStory}>
            <div className="relative">
              <StoryRing
                size={40}
                name=""
                avatarUrl={friendAvatar}
                hasUnseenStory={hasStory}
                onClick={onOpenStory}
              />
            </div>
            <div>
              <div className="flex items-center space-x-1.5">
                <span className="text-xs font-semibold text-white">{friendName}</span>
                {hasStory && (
                  <span className="text-[9px] px-1.5 py-0.2 rounded-full bg-[#E0245E]/20 text-[#FF8FA9] font-medium">
                    Story
                  </span>
                )}
              </div>
              <span className="text-[10px] text-[#19D3F0]">Online • Tap profile for story</span>
            </div>
          </div>
        </div>

        <div className="flex items-center space-x-2">
          <button onClick={onStartCall} className="p-2 rounded-full hover:bg-white/5 text-[#FF8FA9]">
            <Phone className="w-4 h-4" />
          </button>
          <button onClick={onStartCall} className="p-2 rounded-full hover:bg-white/5 text-[#FF8FA9]">
            <Video className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Messages List */}
      <div className="flex-1 overflow-y-auto px-4 py-4 space-y-3">
        <div className="text-center my-2">
          <span className="text-[10px] text-[#B89AA6] bg-[#1E0A14] px-3 py-1 rounded-full border border-white/5">
            🔒 End-to-end encrypted with TweetNaCl
          </span>
        </div>

        {messages.map((msg) => (
          <div
            key={msg.id}
            className={`flex flex-col ${msg.sender === 'me' ? 'items-end' : 'items-start'}`}
          >
            <div
              className={`max-w-[75%] px-3.5 py-2.5 rounded-2xl text-xs shadow-md ${
                msg.sender === 'me'
                  ? 'bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white rounded-br-sm'
                  : 'bg-[#2B0F1E] text-[#F8E8EE] rounded-bl-sm border border-white/5'
              }`}
            >
              <p>{msg.text}</p>
              <span className="block text-[9px] text-right mt-1 opacity-70">{msg.time}</span>
            </div>
          </div>
        ))}
      </div>

      {/* Chat Composer */}
      <div className="p-3 bg-[#1E0A14] border-t border-white/10 flex items-center space-x-2">
        <input
          type="text"
          value={inputText}
          onChange={(e) => setInputText(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && handleSendMessage()}
          placeholder={`Message ${friendName}...`}
          className="flex-1 py-2.5 px-4 rounded-full bg-[#14060C] border border-white/10 text-xs text-white placeholder-[#B89AA6] focus:outline-none focus:border-[#E0245E]"
        />
        <button
          onClick={handleSendMessage}
          className="w-10 h-10 rounded-full bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white flex items-center justify-center shadow-md hover:scale-105 transition-transform"
        >
          <Send className="w-4 h-4" />
        </button>
      </div>
    </div>
  );
}
