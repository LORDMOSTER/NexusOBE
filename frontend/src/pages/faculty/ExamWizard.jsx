import React, { useState, useRef, useEffect } from 'react';
import { Editor } from '@tinymce/tinymce-react';

const ExamWizard = () => {
    const [step, setStep] = useState(1);
    const [loading, setLoading] = useState(false);
    
    // Form State
    const [config, setConfig] = useState({
        subject: '',
        examType: 'CAT-1',
        pattern: 1,
        teacherId: 1, // Mock or fetch from auth context
        courseId: 101, // Mock or fetch based on subject
        date: '',
        department: '',
        yearSem: '',
        maxMarks: '100',
        duration: '3 Hours'
    });

    const [settings, setSettings] = useState(null);
    const [courses, setCourses] = useState([]);
    const [filteredCourses, setFilteredCourses] = useState([]);
    const [showDropdown, setShowDropdown] = useState(false);
    
    // Departments
    const [departments, setDepartments] = useState([]);
    const [showDeptDropdown, setShowDeptDropdown] = useState(false);
    
    const [editorContent, setEditorContent] = useState('');
    const editorRef = useRef(null);
    const wrapperRef = useRef(null);
    const deptWrapperRef = useRef(null);

    // Fetch Institution Settings, Courses, and Departments on Mount
    useEffect(() => {
        fetch('http://localhost:8080/api/settings')
            .then(res => res.json())
            .then(data => setSettings(data))
            .catch(err => console.error('Error fetching settings:', err));
            
        fetch('http://localhost:8080/api/courses/all')
            .then(res => res.json())
            .then(data => setCourses(data))
            .catch(err => console.error('Error fetching courses:', err));
            
        fetch('http://localhost:8080/api/department/all')
            .then(res => res.json())
            .then(data => setDepartments(data))
            .catch(err => console.error('Error fetching departments:', err));
    }, []);

    useEffect(() => {
        // Handle click outside to close dropdowns
        function handleClickOutside(event) {
            if (wrapperRef.current && !wrapperRef.current.contains(event.target)) {
                setShowDropdown(false);
            }
            if (deptWrapperRef.current && !deptWrapperRef.current.contains(event.target)) {
                setShowDeptDropdown(false);
            }
        }
        document.addEventListener("mousedown", handleClickOutside);
        return () => document.removeEventListener("mousedown", handleClickOutside);
    }, [wrapperRef, deptWrapperRef]);

    const handleConfigChange = (e) => {
        setConfig({ ...config, [e.target.name]: e.target.value });
    };

    const handleSubjectChange = (e) => {
        const val = e.target.value;
        setConfig({ ...config, subject: val });
        
        if (val.trim() === '') {
            setFilteredCourses([]);
            setShowDropdown(false);
        } else {
            const filtered = courses.filter(c => 
                (c.courseId && c.courseId.toLowerCase().includes(val.toLowerCase())) || 
                (c.courseName && c.courseName.toLowerCase().includes(val.toLowerCase()))
            );
            setFilteredCourses(filtered);
            setShowDropdown(true);
        }
    };

    const handleSelectCourse = (course) => {
        setConfig({ 
            ...config, 
            subject: `${course.courseId} ${course.courseName}`,
            courseId: course.courseId
        });
        setShowDropdown(false);
    };

    const getShortName = (name) => {
        const map = {
            "Computer Science and Engineering": "CSE",
            "Electrical and Electronics Engineering": "EEE",
            "Electronics and Communication Engineering": "ECE",
            "Information Technology": "IT",
            "Artificial Intelligence and Data Science": "AIDS",
            "Mechanical Engineering": "MECH",
            "Civil Engineering": "CIVIL"
        };
        if (map[name]) return map[name];
        
        return name.split(' ')
            .filter(word => !['and', 'of', 'the', 'for'].includes(word.toLowerCase()))
            .map(word => word[0].toUpperCase())
            .join('');
    };

    const handleDeptToggle = (dept) => {
        // If "Common to All" is selected
        if (dept === 'Common to All') {
            setConfig({ ...config, department: 'Common to All' });
            return;
        }

        const shortName = getShortName(dept.departmentName);
        let currentDepts = config.department.split(', ').filter(Boolean);

        // If toggling a specific dept and it was previously "Common to All", clear it first
        if (currentDepts.includes('Common to All')) {
            currentDepts = [];
        }

        if (currentDepts.includes(shortName)) {
            currentDepts = currentDepts.filter(d => d !== shortName);
        } else {
            currentDepts.push(shortName);
        }
        
        setConfig({ ...config, department: currentDepts.join(', ') });
    };

    const isDeptSelected = (shortName) => {
        const currentDepts = config.department.split(', ').filter(Boolean);
        return currentDepts.includes(shortName);
    };

    const generateQPCode = (config) => {
        let code = '';
        // 1. Exam Type
        if (config.examType === 'CAT-1') code += 'C1';
        else if (config.examType === 'CAT-2') code += 'C2';
        else if (config.examType === 'END_SEM') code += 'ES';
        else code += 'XX';

        // 2. Department
        if (config.department) {
            if (config.department.includes('Common to All')) {
                code += 'CM';
            } else {
                // First two letters of the first department
                const firstDept = config.department.split(',')[0].trim();
                code += firstDept.substring(0, 2).toUpperCase();
            }
        } else {
            code += 'XX';
        }

        // 3. Date
        if (config.date) {
            const dateParts = config.date.split('-'); // YYYY-MM-DD
            if (dateParts.length === 3) {
                code += dateParts[2]; // DD
            } else {
                code += 'XX';
            }
        } else {
            code += 'XX';
        }
        
        return code.replace(/[^A-Z0-9]/gi, '').toUpperCase();
    };

    const formatDate = (dateStr) => {
        if (!dateStr) return '';
        const parts = dateStr.split('-');
        if (parts.length === 3) {
            return `${parts[2]}-${parts[1]}-${parts[0]}`;
        }
        return dateStr;
    };

    const buildHeaderHtml = (settings, config) => {
        const instName = settings?.institutionName || 'INSTITUTION NAME';
        const affText = settings?.affiliationText || 'Affiliation Text';
        const qpCode = generateQPCode(config);
        const formattedDate = formatDate(config.date);
        
        return `
            <div style="border: 1px solid black; padding: 2rem; background: white; margin-bottom: 2rem;">
                <div style="text-align: center; margin-bottom: 2rem; font-family: 'Times New Roman', serif;">
                    <h1 style="font-size: 1.25rem; font-weight: bold; margin: 0 0 0.5rem 0;">${instName}</h1>
                    <p style="font-size: 1rem; margin: 0;">${affText}</p>
                </div>
                
                <table style="width: 100%; font-family: 'Times New Roman', serif; font-size: 14px; font-weight: bold; border-collapse: separate; border-spacing: 0 10px;">
                    <tr>
                        <td style="width: 15%;">REGISTER No. :</td>
                        <td style="width: 35%;"><div style="display: flex; gap: 2px;">${[...Array(12)].map(() => '<div style="width: 20px; height: 24px; border: 1px solid black;"></div>').join('')}</div></td>
                        <td style="width: 15%;">CODE :</td>
                        <td style="width: 35%;"><div style="display: flex; gap: 2px;">${
                            qpCode.length > 0 
                            ? qpCode.split('').map(char => '<div style="width: 20px; height: 24px; border: 1px solid black; display: flex; align-items: center; justify-content: center;">' + char + '</div>').join('')
                            : [...Array(6)].map(() => '<div style="width: 20px; height: 24px; border: 1px solid black;"></div>').join('')
                        }</div></td>
                    </tr>
                    <tr>
                        <td>ACADEMIC YEAR :</td>
                        <td><div style="width: 200px; height: 24px; border: 1px solid black;"></div></td>
                        <td>YEAR / SEM :</td>
                        <td><div style="width: 150px; height: 24px; border: 1px solid black; padding-left: 5px;">${config.yearSem}</div></td>
                    </tr>
                    <tr>
                        <td>EXAM TYPE :</td>
                        <td><div style="width: 200px; height: 24px; border: 1px solid black; padding-left: 5px;">${config.examType}</div></td>
                        <td>MAX MARKS :</td>
                        <td><div style="width: 150px; height: 24px; border: 1px solid black; padding-left: 5px;">${config.maxMarks}</div></td>
                    </tr>
                    <tr>
                        <td>DEPARTMENT :</td>
                        <td><div style="width: 200px; height: 24px; border: 1px solid black; padding-left: 5px;">${config.department}</div></td>
                        <td>DURATION :</td>
                        <td><div style="width: 150px; height: 24px; border: 1px solid black; padding-left: 5px;">${config.duration}</div></td>
                    </tr>
                    <tr>
                        <td>DATE :</td>
                        <td><div style="width: 200px; height: 24px; border: 1px solid black; padding-left: 5px;">${formattedDate}</div></td>
                        <td colspan="2"></td>
                    </tr>
                </table>
                <div style="margin-top: 1rem; border-top: 1px solid black; padding-top: 1rem; display: flex; align-items: center; gap: 1rem; font-family: 'Times New Roman', serif; font-size: 14px; font-weight: bold;">
                    <span>SUBJECT CODE & NAME :</span>
                    <div style="flex: 1; height: 24px; border: 1px solid black; padding-left: 5px;">${config.subject}</div>
                </div>
            </div>
        `;
    };

    const [partAHtml, setPartAHtml] = useState('');
    const [partBHtml, setPartBHtml] = useState('');
    const [partCHtml, setPartCHtml] = useState('');
    const [generatingPart, setGeneratingPart] = useState(null);

    const updateEditorContent = (partA, partB, partC) => {
        const headerHtml = buildHeaderHtml(settings, config);
        
        let combinedTable = `<table border="1" cellpadding="5" cellspacing="0" style="width:100%; border-collapse: collapse; font-family: 'Times New Roman', Times, serif;">`;
        
        const extractRows = (htmlStr) => htmlStr ? htmlStr.replace(/<table[^>]*>/i, '').replace(/<\/table>/i, '') : '';
        
        combinedTable += extractRows(partA);
        combinedTable += extractRows(partB);
        if (config.pattern.toString() === '2') {
            combinedTable += extractRows(partC);
        }
        
        combinedTable += `</table>`;
        
        const finalHtml = headerHtml + combinedTable;
        setEditorContent(finalHtml);
        if (editorRef.current) {
            editorRef.current.setContent(finalHtml);
        }
    };

    const handleGeneratePart = async (part) => {
        setGeneratingPart(part);
        
        try {
            const res = await fetch('http://localhost:8080/api/exam/generate', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    examType: config.examType,
                    units: '', 
                    subject: config.subject,
                    pattern: parseInt(config.pattern),
                    part: part
                })
            });
            
            const aiTableHtml = await res.text();
            
            let newA = partAHtml;
            let newB = partBHtml;
            let newC = partCHtml;
            
            if (part === 'A') { newA = aiTableHtml; setPartAHtml(aiTableHtml); }
            if (part === 'B') { newB = aiTableHtml; setPartBHtml(aiTableHtml); }
            if (part === 'C') { newC = aiTableHtml; setPartCHtml(aiTableHtml); }
            
            updateEditorContent(newA, newB, newC);
            
        } catch (error) {
            console.error('Error generating part:', error);
            alert(`Failed to generate Part ${part}.`);
        } finally {
            setGeneratingPart(null);
        }
    };

    const handleSave = async () => {
        if (!editorRef.current) return;
        
        const finalContent = editorRef.current.getContent();
        
        try {
            const res = await fetch('http://localhost:8080/api/exams/add', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    teacherId: config.teacherId,
                    courseId: config.courseId,
                    htmlContent: finalContent,
                    title: `${config.examType} - ${config.subject}`,
                    status: 'DRAFT'
                })
            });
            
            if (res.ok) {
                alert('Exam saved successfully!');
            } else {
                alert('Failed to save exam.');
            }
        } catch (error) {
            console.error('Error saving exam:', error);
            alert('An error occurred while saving.');
        }
    };

    return (
        <div style={{ padding: '2rem', fontFamily: 'Inter, sans-serif', maxWidth: '1200px', margin: '0 auto' }}>
            <h2 style={{ fontSize: '1.875rem', fontWeight: 'bold', marginBottom: '2rem', color: '#1a202c' }}>Exam Generation Wizard</h2>
            
            {step === 1 && (
                <div style={{ background: 'white', padding: '2.5rem', borderRadius: '1rem', boxShadow: '0 10px 15px -3px rgba(0, 0, 0, 0.1), 0 4px 6px -2px rgba(0, 0, 0, 0.05)' }}>
                    <h3 style={{ fontSize: '1.25rem', fontWeight: '600', marginBottom: '1.5rem', color: '#2d3748' }}>Step 1: Configuration</h3>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.5rem' }}>
                        <div ref={wrapperRef} style={{ position: 'relative' }}>
                            <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Subject Name / Code</label>
                            <input 
                                type="text" name="subject" value={config.subject} onChange={handleSubjectChange}
                                onFocus={() => {
                                    if (config.subject.trim() !== '' && filteredCourses.length > 0) {
                                        setShowDropdown(true);
                                    }
                                }}
                                placeholder="e.g. CS8492 Database Management Systems"
                                style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', boxSizing: 'border-box' }}
                            />
                            {showDropdown && filteredCourses.length > 0 && (
                                <ul style={{
                                    position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 10,
                                    background: 'white', border: '1px solid #e2e8f0', borderRadius: '0.5rem',
                                    marginTop: '0.25rem', padding: '0', listStyle: 'none', maxHeight: '200px', overflowY: 'auto',
                                    boxShadow: '0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06)'
                                }}>
                                    {filteredCourses.map((course, idx) => (
                                        <li 
                                            key={idx}
                                            onClick={() => handleSelectCourse(course)}
                                            style={{ padding: '0.75rem 1rem', cursor: 'pointer', borderBottom: idx < filteredCourses.length - 1 ? '1px solid #edf2f7' : 'none' }}
                                            onMouseEnter={(e) => e.currentTarget.style.backgroundColor = '#edf2f7'}
                                            onMouseLeave={(e) => e.currentTarget.style.backgroundColor = 'white'}
                                        >
                                            <span style={{ fontWeight: 'bold', color: '#2b6cb0' }}>{course.courseId}</span> - {course.courseName}
                                        </li>
                                    ))}
                                </ul>
                            )}
                        </div>
                        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '1.5rem' }}>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Exam Type</label>
                                <select name="examType" value={config.examType} onChange={handleConfigChange} style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', background: 'white' }}>
                                    <option value="CAT-1">CAT-1</option>
                                    <option value="CAT-2">CAT-2</option>
                                    <option value="END_SEM">End Semester</option>
                                </select>
                            </div>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Blueprint Pattern</label>
                                <select name="pattern" value={config.pattern} onChange={handleConfigChange} style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', background: 'white' }}>
                                    <option value="1">Pattern 1 (Part B: 16 marks)</option>
                                    <option value="2">Pattern 2 (Part B: 13, Part C: 15)</option>
                                </select>
                            </div>
                        </div>
                        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '1.5rem' }}>
                            <div ref={deptWrapperRef} style={{ position: 'relative' }}>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Department</label>
                                <div 
                                    onClick={() => setShowDeptDropdown(!showDeptDropdown)}
                                    style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', background: 'white', cursor: 'pointer', minHeight: '46px', boxSizing: 'border-box' }}
                                >
                                    {config.department || <span style={{color: '#a0aec0'}}>Select Departments...</span>}
                                </div>
                                {showDeptDropdown && (
                                    <div style={{
                                        position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 10,
                                        background: 'white', border: '1px solid #e2e8f0', borderRadius: '0.5rem',
                                        marginTop: '0.25rem', padding: '0.5rem', maxHeight: '200px', overflowY: 'auto',
                                        boxShadow: '0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06)'
                                    }}>
                                        <label style={{ display: 'flex', alignItems: 'center', padding: '0.5rem', cursor: 'pointer', borderBottom: '1px solid #edf2f7' }}>
                                            <input 
                                                type="checkbox" 
                                                checked={isDeptSelected('Common to All')}
                                                onChange={() => handleDeptToggle('Common to All')}
                                                style={{ marginRight: '0.5rem' }}
                                            />
                                            <strong>Common to All</strong>
                                        </label>
                                        {departments.map(dept => {
                                            const shortName = getShortName(dept.departmentName);
                                            return (
                                                <label key={dept.departmentCode} style={{ display: 'flex', alignItems: 'center', padding: '0.5rem', cursor: 'pointer', borderBottom: '1px solid #edf2f7' }}>
                                                    <input 
                                                        type="checkbox" 
                                                        checked={isDeptSelected(shortName)}
                                                        onChange={() => handleDeptToggle(dept)}
                                                        style={{ marginRight: '0.5rem' }}
                                                    />
                                                    {dept.departmentName} ({shortName})
                                                </label>
                                            );
                                        })}
                                    </div>
                                )}
                            </div>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Year / Sem</label>
                                <input type="text" name="yearSem" value={config.yearSem} onChange={handleConfigChange} placeholder="e.g. II / III" style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', boxSizing: 'border-box' }} />
                            </div>
                        </div>
                        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '1.5rem' }}>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Date</label>
                                <input type="date" name="date" value={config.date} onChange={handleConfigChange} style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', boxSizing: 'border-box' }} />
                            </div>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Max Marks</label>
                                <input type="text" name="maxMarks" value={config.maxMarks} onChange={handleConfigChange} style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', boxSizing: 'border-box' }} />
                            </div>
                            <div>
                                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: '500', color: '#4a5568', marginBottom: '0.5rem' }}>Duration</label>
                                <input type="text" name="duration" value={config.duration} onChange={handleConfigChange} style={{ width: '100%', padding: '0.75rem', borderRadius: '0.5rem', border: '1px solid #e2e8f0', boxSizing: 'border-box' }} />
                            </div>
                        </div>
                        
                        <button 
                            onClick={() => {
                                setStep(2);
                                updateEditorContent('', '', '');
                            }}
                            style={{ marginTop: '1rem', padding: '0.875rem 1.5rem', background: '#3182ce', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: 'pointer', transition: 'background-color 0.2s' }}
                        >
                            Proceed to Generation &rarr;
                        </button>
                    </div>
                </div>
            )}

            {step === 2 && (
                <div style={{ background: 'white', padding: '2.5rem', borderRadius: '1rem', boxShadow: '0 10px 15px -3px rgba(0, 0, 0, 0.1)' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1.5rem' }}>
                        <h3 style={{ fontSize: '1.25rem', fontWeight: '600', color: '#2d3748' }}>Step 2: Editor View</h3>
                    </div>

                    <div style={{ display: 'flex', gap: '1rem', marginBottom: '1.5rem', flexWrap: 'wrap' }}>
                        <button 
                            onClick={() => handleGeneratePart('A')} 
                            disabled={generatingPart !== null}
                            style={{ padding: '0.75rem 1.5rem', background: '#4299e1', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: generatingPart !== null ? 'not-allowed' : 'pointer', opacity: generatingPart !== null && generatingPart !== 'A' ? 0.6 : 1 }}
                        >
                            {generatingPart === 'A' ? 'Generating Part A...' : 'Generate Part A'}
                        </button>
                        <button 
                            onClick={() => handleGeneratePart('B')} 
                            disabled={generatingPart !== null}
                            style={{ padding: '0.75rem 1.5rem', background: '#4299e1', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: generatingPart !== null ? 'not-allowed' : 'pointer', opacity: generatingPart !== null && generatingPart !== 'B' ? 0.6 : 1 }}
                        >
                            {generatingPart === 'B' ? 'Generating Part B...' : 'Generate Part B'}
                        </button>
                        {config.pattern.toString() === '2' && (
                            <button 
                                onClick={() => handleGeneratePart('C')} 
                                disabled={generatingPart !== null}
                                style={{ padding: '0.75rem 1.5rem', background: '#4299e1', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: generatingPart !== null ? 'not-allowed' : 'pointer', opacity: generatingPart !== null && generatingPart !== 'C' ? 0.6 : 1 }}
                            >
                                {generatingPart === 'C' ? 'Generating Part C...' : 'Generate Part C'}
                            </button>
                        )}
                        <div style={{ flex: 1 }}></div>
                        <button 
                            onClick={handleSave}
                            disabled={generatingPart !== null}
                            style={{ padding: '0.75rem 1.5rem', background: '#38a169', color: 'white', fontWeight: '600', borderRadius: '0.5rem', border: 'none', cursor: generatingPart !== null ? 'not-allowed' : 'pointer', opacity: generatingPart !== null ? 0.6 : 1 }}
                        >
                            Save Final Exam
                        </button>
                    </div>

                    <div style={{ position: 'relative' }}>
                        {generatingPart !== null && (
                            <div style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, background: 'rgba(255,255,255,0.7)', zIndex: 10, display: 'flex', alignItems: 'center', justifyContent: 'center', borderRadius: '0.5rem' }}>
                                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
                                    <div className="spinner" style={{ border: '4px solid rgba(0,0,0,0.1)', width: '40px', height: '40px', borderRadius: '50%', borderLeftColor: '#3182ce', animation: 'spin 1s linear infinite', marginBottom: '1rem' }}></div>
                                    <p style={{ color: '#2b6cb0', fontWeight: 'bold' }}>AI is crafting questions for Part {generatingPart}...</p>
                                </div>
                            </div>
                        )}
                        <Editor
                            apiKey="qqc9q8kjyuvcqlqebbogiin20lpr9el6kct9ygmfwb8dhfej"
                            onInit={(evt, editor) => editorRef.current = editor}
                            initialValue={editorContent}
                            init={{
                                height: 800,
                                menubar: true,
                                plugins: [
                                    'advlist autolink lists link image charmap print preview anchor',
                                    'searchreplace visualblocks code fullscreen',
                                    'insertdatetime media table paste code help wordcount'
                                ],
                                toolbar: 'undo redo | formatselect | ' +
                                'bold italic backcolor | alignleft aligncenter ' +
                                'alignright alignjustify | bullist numlist outdent indent | ' +
                                'removeformat | table | help',
                                content_style: 'body { font-family:Times New Roman,serif; font-size:14px }',
                            }}
                        />
                    </div>
                </div>
            )}
        </div>
    );
};

export default ExamWizard;

