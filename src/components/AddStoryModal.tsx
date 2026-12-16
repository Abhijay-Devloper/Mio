import React, { useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { X, Camera, Image as ImageIcon, Sparkles, Plus } from 'lucide-react';

interface AddStoryModalProps {
  onClose: () => void;
  onAddStory: (mediaUrl: string, caption: string) => void;
}

export function AddStoryModal({ onClose, onAddStory }: AddStoryModalProps) {
  const [selectedImage, setSelectedImage] = useState<string>(
    'https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=800'
  );
  const [caption, setCaption] = useState<string>('@y.sujall 👾💪😊');

  const presetImages = [
    'https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=800',
    'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=800',
    'https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?w=800',
    'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=800',
  ];

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      className="absolute inset-0 z-50 bg-black/80 backdrop-blur-md flex flex-col justify-end"
    >
      <motion.div
        initial={{ y: '100%' }}
        animate={{ y: 0 }}
        exit={{ y: '100%' }}
        transition={{ type: 'spring', damping: 25, stiffness: 250 }}
        className="bg-[#1E0A14] border-t border-[#FF8FA9]/30 rounded-t-3xl p-5 shadow-2xl flex flex-col max-h-[85vh]"
      >
        <div className="w-10 h-1 bg-white/30 rounded-full mx-auto mb-4" />
        
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center space-x-2">
            <Sparkles className="w-5 h-5 text-[#FF8FA9]" />
            <h3 className="text-base font-semibold text-white">Add Image to Your Story</h3>
          </div>
          <button onClick={onClose} className="text-white/50 hover:text-white">
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Preview Container */}
        <div className="relative w-full h-48 rounded-2xl overflow-hidden mb-4 bg-[#14060C] border border-white/10">
          <img src={selectedImage} alt="Story Preview" className="w-full h-full object-cover" />
          <div className="absolute inset-0 bg-gradient-to-t from-black/60 to-transparent" />
          <div className="absolute bottom-3 left-3 bg-black/40 backdrop-blur-md px-3 py-1 rounded-full border border-white/15 text-xs text-white">
            {caption || 'Your story caption'}
          </div>
        </div>

        {/* Preset Picker */}
        <div className="mb-4">
          <label className="block text-[11px] font-medium text-[#FF8FA9] mb-2">Choose Photo Preset</label>
          <div className="grid grid-cols-4 gap-2">
            {presetImages.map((img, idx) => (
              <div
                key={idx}
                onClick={() => setSelectedImage(img)}
                className={`relative h-16 rounded-xl overflow-hidden border-2 cursor-pointer transition-all ${
                  selectedImage === img ? 'border-[#E0245E] scale-105 shadow-lg' : 'border-white/10 opacity-70 hover:opacity-100'
                }`}
              >
                <img src={img} alt="preset" className="w-full h-full object-cover" />
              </div>
            ))}
          </div>
        </div>

        {/* Caption Input */}
        <div className="mb-5">
          <label className="block text-[11px] font-medium text-[#FF8FA9] mb-1.5">Story Caption / Tag</label>
          <input
            type="text"
            value={caption}
            onChange={(e) => setCaption(e.target.value)}
            placeholder="Add text or sticker..."
            className="w-full px-3.5 py-2.5 rounded-xl bg-[#2B0F1E] border border-white/10 text-white text-xs focus:outline-none focus:border-[#E0245E]"
          />
        </div>

        {/* Submit Button */}
        <button
          onClick={() => {
            onAddStory(selectedImage, caption);
            onClose();
          }}
          className="w-full py-3 rounded-xl bg-gradient-to-r from-[#E0245E] to-[#9B1237] text-white text-xs font-semibold shadow-md active:scale-98 transition-transform"
        >
          Share to Your Story
        </button>
      </motion.div>
    </motion.div>
  );
}
