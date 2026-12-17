import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Facebook, Twitter, Instagram, Linkedin, MapPin, Phone, Mail, Compass } from 'lucide-react';
import api from '../../services/api';
import './styles/Footer.css';

const Footer = () => {
  const [siteInfo, setSiteInfo] = useState(null);

  useEffect(() => {
    api.get('/platform/settings/public')
      .then(res => {
        const data = res.data.data || res.data;
        setSiteInfo(data);
      })
      .catch(err => {
        console.error('Failed to fetch footer settings:', err);
      });
  }, []);

  const getSocialLink = (url) => {
    return url && url.trim() !== '' ? url : '#';
  };

  return (
    <footer className="footer">
      <div className="footer-container">
        <div className="footer-section brand-section">
          <Link to="/" className="footer-logo">
            <span className="inline-flex items-center justify-center w-8 h-8 rounded-xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 mr-2">
              <Compass size={17} strokeWidth={1.75} />
            </span>
            Aurelia<span>Travel</span>
          </Link>
          <p className="footer-text">
            Curated boutique stays across Sri Lanka, paired with weather-aware itineraries and thoughtful island routing.
          </p>
          <div className="footer-contact-info">
            {siteInfo?.office_address && (
              <span>
                <MapPin size={15} strokeWidth={1.75} />
                {siteInfo.office_address}
              </span>
            )}
            {siteInfo?.contact_phone && (
              <span>
                <Phone size={15} strokeWidth={1.75} />
                {siteInfo.contact_phone}
              </span>
            )}
            {siteInfo?.support_email && (
              <span>
                <Mail size={15} strokeWidth={1.75} />
                {siteInfo.support_email}
              </span>
            )}
          </div>
        </div>

        <div className="footer-section">
          <h4 className="footer-heading">Explore</h4>
          <ul className="footer-links">
            <li><Link to="/travel-plan" className="footer-link">Smart Trip Planner</Link></li>
            <li><Link to="/hotel-showcase" className="footer-link">Handpicked Stays</Link></li>
            <li><Link to="/hotels" className="footer-link">Search Properties</Link></li>
            <li><Link to="/about" className="footer-link">Our Approach</Link></li>
          </ul>
        </div>

        <div className="footer-section">
          <h4 className="footer-heading">Hospitality</h4>
          <ul className="footer-links">
            <li><Link to="/list-property" className="footer-link">List Your Property</Link></li>
            <li><Link to="/contact" className="footer-link">Concierge Support</Link></li>
            <li><Link to="/profile" className="footer-link">My Trips Hub</Link></li>
            <li><Link to="/profile/safety" className="footer-link">Traveler Safety</Link></li>
          </ul>
        </div>

        <div className="footer-section">
          <h4 className="footer-heading">Connect</h4>
          <p className="footer-text" style={{ marginBottom: '16px' }}>
            Seasonal island notes, new heritage villas, and coastal openings across Sri Lanka.
          </p>
          <div className="footer-social">
            <a
              href={getSocialLink(siteInfo?.facebook_url)}
              target="_blank"
              rel="noopener noreferrer"
              className="footer-social-item"
              aria-label="Facebook"
            >
              <Facebook size={16} strokeWidth={1.75} />
            </a>
            <a
              href={getSocialLink(siteInfo?.twitter_url)}
              target="_blank"
              rel="noopener noreferrer"
              className="footer-social-item"
              aria-label="Twitter"
            >
              <Twitter size={16} strokeWidth={1.75} />
            </a>
            <a
              href={getSocialLink(siteInfo?.instagram_url)}
              target="_blank"
              rel="noopener noreferrer"
              className="footer-social-item"
              aria-label="Instagram"
            >
              <Instagram size={16} strokeWidth={1.75} />
            </a>
            <a href="#" className="footer-social-item" aria-label="LinkedIn">
              <Linkedin size={16} strokeWidth={1.75} />
            </a>
          </div>
        </div>
      </div>

      <div className="footer-bottom">
        <p>&copy; {new Date().getFullYear()} Aurelia Travel Sri Lanka. All rights reserved.</p>
      </div>
    </footer>
  );
};

export default Footer;
