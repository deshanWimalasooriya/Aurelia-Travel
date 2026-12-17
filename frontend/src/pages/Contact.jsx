import { useState, useEffect } from 'react';
import { Mail, Phone, MapPin, Send, CheckCircle2 } from 'lucide-react';
import { useUser } from '../context/userContext';
import api from '../services/api';

const Contact = () => {
  const { user } = useUser();
  const [status, setStatus] = useState('');
  const [sentNotice, setSentNotice] = useState(false);
  const [siteInfo, setSiteInfo] = useState(null);

  const [formData, setFormData] = useState({
    fullName: '',
    email: '',
    message: ''
  });

  useEffect(() => {
    api.get('/platform/settings/public')
      .then(res => {
        const data = res.data.data || res.data;
        setSiteInfo(data);
      })
      .catch(err => console.error('Failed to fetch site contact info:', err));
  }, []);

  useEffect(() => {
    if (user) {
      setFormData(prev => ({
        ...prev,
        fullName: user.username || user.first_name || user.name || '',
        email: user.email || ''
      }));
    }
  }, [user]);

  const handleInputChange = (e) => {
    const { name, value } = e.target;
    setFormData(prev => ({
      ...prev,
      [name]: value
    }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setStatus('sending');
    setSentNotice(false);

    try {
      const response = await api.post('/platform/contact', {
        name: formData.fullName,
        email: formData.email,
        message: formData.message
      });

      if (response.data.success) {
        setStatus('sent');
        setSentNotice(true);
        setFormData(prev => ({ ...prev, message: '' }));
      }
    } catch (err) {
      console.error('Message Error:', err);
      alert('Failed to send message. Please try again later.');
    } finally {
      setStatus('');
    }
  };

  return (
    <div className="bg-slate-50 dark:bg-slate-950 min-h-[calc(100vh-76px)] py-16 lg:py-24">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
        <div className="max-w-2xl mb-12 space-y-2.5">
          <span className="text-xs font-semibold uppercase tracking-[0.14em] text-blue-600 dark:text-blue-400 block">
            CONCIERGE SUPPORT
          </span>
          <h1 className="font-serif text-4xl sm:text-5xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
            Get in Touch
          </h1>
          <p className="text-base text-slate-600 dark:text-slate-400 leading-relaxed">
            Questions about an upcoming reservation, bespoke Sri Lanka routing, or listing your property? Our team responds promptly.
          </p>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
          {/* Contact Info Card */}
          <div className="lg:col-span-5 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200/80 dark:border-slate-800 p-8 shadow-sm shadow-slate-900/5 space-y-7 h-fit">
            <div>
              <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
                Contact Information
              </h2>
              <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
                Reach our Colombo hospitality desk directly.
              </p>
            </div>

            <div className="space-y-5">
              <div className="flex items-start gap-4">
                <div className="rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex-shrink-0">
                  <Mail size={19} strokeWidth={1.75} />
                </div>
                <div>
                  <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400 block">
                    Email
                  </span>
                  <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 mt-0.5">
                    {siteInfo?.support_email || 'support@aureliatravel.lk'}
                  </p>
                </div>
              </div>

              <div className="flex items-start gap-4">
                <div className="rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex-shrink-0">
                  <Phone size={19} strokeWidth={1.75} />
                </div>
                <div>
                  <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400 block">
                    Phone
                  </span>
                  <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 mt-0.5 tabular-nums">
                    {siteInfo?.contact_phone || '+94 11 234 5678'}
                  </p>
                </div>
              </div>

              <div className="flex items-start gap-4">
                <div className="rounded-xl p-2.5 bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex-shrink-0">
                  <MapPin size={19} strokeWidth={1.75} />
                </div>
                <div>
                  <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:text-slate-400 block">
                    Office
                  </span>
                  <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 mt-0.5">
                    {siteInfo?.office_address || '42 Galle Face Center Rd, Colombo 03, Sri Lanka'}
                  </p>
                </div>
              </div>
            </div>
          </div>

          {/* Contact Form Card */}
          <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200/80 dark:border-slate-800 p-8 shadow-sm shadow-slate-900/5">
            {sentNotice && (
              <div className="mb-6 p-4 rounded-xl bg-blue-50 dark:bg-blue-950/50 border border-blue-200 dark:border-blue-800 text-sm text-blue-800 dark:text-blue-200 flex items-center gap-2.5">
                <CheckCircle2 size={18} className="text-blue-600 dark:text-blue-400 flex-shrink-0" />
                <span>Thank you! Your message has been received by our hospitality team.</span>
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-5">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-5">
                <div>
                  <label className="block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-400 mb-2">
                    Full Name
                  </label>
                  <input
                    type="text"
                    name="fullName"
                    value={formData.fullName}
                    onChange={handleInputChange}
                    placeholder="Kasun Silva"
                    required
                    className="w-full px-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-sm text-slate-900 dark:text-slate-100 outline-none focus:ring-2 focus:ring-blue-500"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-400 mb-2">
                    Email Address
                  </label>
                  <input
                    type="email"
                    name="email"
                    value={formData.email}
                    onChange={handleInputChange}
                    placeholder="you@example.com"
                    required
                    className="w-full px-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-sm text-slate-900 dark:text-slate-100 outline-none focus:ring-2 focus:ring-blue-500"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold uppercase tracking-wider text-slate-600 dark:text-slate-400 mb-2">
                  Message
                </label>
                <textarea
                  name="message"
                  value={formData.message}
                  onChange={handleInputChange}
                  placeholder="Tell us about your travel dates, preferred stays, or question..."
                  rows={5}
                  required
                  className="w-full px-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-sm text-slate-900 dark:text-slate-100 outline-none focus:ring-2 focus:ring-blue-500 resize-y"
                />
              </div>

              <button
                type="submit"
                disabled={status === 'sending'}
                className="inline-flex items-center justify-center gap-2 px-7 py-3.5 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold transition-colors cursor-pointer disabled:opacity-65"
              >
                <Send size={15} strokeWidth={1.75} />
                <span>{status === 'sending' ? 'Sending...' : 'Send Message'}</span>
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
};

export default Contact;
