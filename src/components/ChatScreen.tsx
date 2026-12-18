import React, { useState, useEffect, useRef } from 'react';
import { StoryRing } from './StoryRing';
import { ArrowLeft, Send, Phone, Video } from 'lucide-react';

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
  const [isPartnerTyping, setIsPartnerTyping] = useState<boolean>(true);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const typingTimerRef = useRef<NodeJS.Timeout | null>(null);

  // Auto-scroll to bottom when messages change or typing state updates
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isPartnerTyping]);

  // Clean up timers on unmount
  useEffect(() => {
    return () => {
      if (typingTimerRef.current) clearTimeout(typingTimerRef.current);
    };
  }, []);

  const handleSendMessage = () => {
    if (!inputText.trim()) return;
    const userText = inputText.trim();
    setMessages((prev) => [
      ...prev,
      { id: Date.now().toString(), sender: 'me', text: userText, time: 'Now' },
    ]);
    setInputText('');

    // Simulate User B starting to type after user sends a message
    if (typingTimerRef.current) clearTimeout(typingTimerRef.current);
    typingTimerRef.current = setTimeout(() => {
      setIsPartnerTyping(true);
      // User B finishes typing and replies
      typingTimerRef.current = setTimeout(() => {
        setIsPartnerTyping(false);
        const replies = [
          'Aww you make my day so bright ❤️✨',
          'I was just about to text you that! 🥰',
          'Cannot wait to see you soon! 🌸',
          'Always thinking of you 💕',
        ];
        const randomReply = replies[Math.floor(Math.random() * replies.length)];
        setMessages((prev) => [
          ...prev,
          { id: (Date.now() + 1).toString(), sender: 'them', text: randomReply, time: 'Just now' },
        ]);
      }, 3200);
    }, 800);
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
              {isPartnerTyping ? (
                <div className="flex items-center space-x-1">
                  <span className="w-1.5 h-1.5 rounded-full bg-[#19D3F0] animate-pulse" />
                  <span className="text-[10px] font-medium text-[#19D3F0] tracking-wide animate-pulse">
                    typing...
                  </span>
                </div>
              ) : (
                <span className="text-[10px] text-[#19D3F0]">Online • Tap profile for story</span>
              )}
            </div>
          </div>
        </div>

        <div className="flex items-center space-x-1.5">
          {/* Simulation Toggle for User B Typing */}
          <button
            onClick={() => setIsPartnerTyping((prev) => !prev)}
            className={`px-2 py-1 rounded-full text-[10px] font-medium transition-all ${
              isPartnerTyping
                ? 'bg-[#19D3F0]/20 text-[#19D3F0] border border-[#19D3F0]/40'
                : 'bg-white/5 text-white/50 hover:text-white border border-white/10'
            }`}
            title="Toggle User B Typing"
          >
            {isPartnerTyping ? '💬 Typing...' : 'Simulate Typing'}
          </button>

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

        {/* WhatsApp-style Texting Animation on the left side of the chats when User B is typing */}
        {isPartnerTyping && (
          <div className="flex items-end space-x-2 self-start pt-1 animate-in fade-in slide-in-from-bottom-2 duration-300">
            <div className="flex items-center">
              <img
                src="/assets/aistudio/whatsapp_typing_transparent.gif"
                alt={`${friendName} is typing...`}
                className="h-10 w-auto object-contain filter drop-shadow-md select-none pointer-events-none"
              />
            </div>
          </div>
        )}

        <div ref={messagesEndRef} />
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
          className="w-10 h-10 rounded-full bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white flex items-center justify-center shadow-md hover:scale-105 transition-transform cursor-pointer"
        >
          <Send className="w-4 h-4" />
        </button>
      </div>
    </div>
  );
}
