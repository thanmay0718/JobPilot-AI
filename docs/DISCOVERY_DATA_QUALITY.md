# Discovery data quality

Use one sample per successful board and retain the public listing ID, observation time, title and official posting URL. Compare provider fields, the sanitized description, canonical record and UI. Strip tracking parameters and avoid sharing private URLs or candidate information.

## Classification

- Internship checks require a word boundary. Internal and international are unrelated to internships. A JavaScript backend title alone cannot establish a Java requirement.
- A single explicit experience range such as “0–2 years of experience” supplies minimum and maximum years. Reversed ranges, missing evidence and competing ranges stay unresolved. Review individual descriptions for preferred qualifications and role-specific exceptions.
- A zero minimum alone does not establish fresher eligibility. Confirm graduation year, degree, geography, work authorization and any role-specific restrictions against the posting. Never classify a senior role as entry level from a default software engineering category.
- Compare titles for internships, SDE and SDE-1, Java, backend, full stack, associate engineer and graduate trainee roles. Report missing evidence separately. These groups can overlap.
- Normalize Bangalore/Bengaluru, Gurgaon/Gurugram and Vizag/Visakhapatnam. Count distinct openings per city. Multiple cities may refer to one job. Review the public description before treating a remote job as eligible in India.
- Keep React Native separate from React and Spring Boot separate from Spring. Verify required and preferred skill evidence separately. The coverage query counts structured required skills only. No rows can mean that extraction is unavailable.
- Check compensation, degree, application deadline and posting date only where supplied. First discovery time is distinct from publication time.

The coverage report groups the six sources by employment, work mode, city and experience minimum. It cannot establish candidate-specific eligibility or resume match percentages.
