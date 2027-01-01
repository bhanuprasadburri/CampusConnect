import {useEffect,useCallback,useState,useRef} from 'react';
import {Link,useParams} from 'react-router-dom';
import {ArrowRight,ArrowLeft,RefreshCw,Search,Plus,CheckCircle2,AlertCircle,ExternalLink,Download,Clock3,ClipboardList} from 'lucide-react';
import QRCode from 'qrcode';
import {apiClient} from '../api/client';
import {useAuth} from '../context/AuthContext';
import {campusDefinitions,homeForRole} from './campusNavigation';

type Row=Record<string,any>;
export type Field={name:string;label:string;type?:string;optional?:boolean;options?:{value:string;label:string}[];min?:number;max?:number;placeholder?:string};
type Action={key:string;label:string;description?:string;fields:Field[]};
const text=(name:string,label:string,optional=false):Field=>({name,label,optional});
const input=(name:string,label:string,type:string,optional=false,min?:number,max?:number):Field=>({name,label,type,optional,min,max});
const choice=(name:string,label:string,values:string[]):Field=>({name,label,options:values.map(v=>({value:v,label:v.replace(/_/g,' ')}))});
const options=(name:string,label:string,rows:Row[],display:(r:Row)=>string):Field=>({name,label,options:rows.map(r=>({value:r.id,label:display(r)}))});
const flag=(name:string,label:string):Field=>({name,label,type:'checkbox',optional:true});
const display=(val:unknown):string=>val===undefined||val===null||val===''?'—':typeof val==='boolean'?val?'Yes':'No':String(val).replace(/^ROLE_/,'').replace(/_/g,' ');
const errorText=(err:any)=>err?.response?.data?.message||err?.message||'Unable to complete the request.';
const labels:Record<string,string>={feeId:'Fee reference',minCgpa:'Minimum CGPA',startsAt:'Starts',endsAt:'Ends',locationAt:'Location updated',dueAt:'Due',createdAt:'Recorded',issuedAt:'Issued',publishedAt:'Published',hallTicketEligible:'Hall ticket eligible',resourceUrl:'Resource',verificationCode:'Verification',receipt:'Receipt',date:'Date'};
const headings=(k:string)=>labels[k]||k.replace(/([A-Z])/g,' $1').replace(/^./,c=>c.toUpperCase());
const descriptions:Record<string,string>={
  admissions:'Manage applications, verify merit, allocate seats and confirm student onboarding.',
  library:'Catalogue, reservations, loans and overdue fees in one workspace.',
  hostel:'Coordinate room capacity, student allocations and out-pass requests.',
  transport:'Manage route allocations, stops and reported vehicle locations.',
  events:'Discover campus activities, publish events and manage registration.',
  grievances:'Submit and follow sensitive cases through an accountable college workflow.',
  'coding-challenges':'Published programming problems, hidden test cases, isolated judge submissions and verdict history.',
  learning:'Create learning paths, complete lessons, and take server-timed assessments.',
  alumni:'A verified alumni network for mentoring and career referrals.',
  recruitment:'Approved company and job publication with consent-controlled applicant access.',
  'exam-office':'Official exam schedules, student seating records and revaluation requests.',
  documents:'Authorized document issuance and public validity verification.',
  finance:'Institution fee ledger, student charges and collection totals.',
  leave:'Faculty leave requests and sequential approvals.',
  'master-data':'Validate student imports and record college-confirmed academic promotion decisions.',
  'project-progress':'Track milestones and weekly progress; showcase approved project outcomes.',
  accreditation:'Define course outcomes, map program outcomes, record assessment evidence and calculate attainment.',
  insights:'Rule-based attendance and result signals for academic support. These are advisory, not automated decisions.',
  payroll:'Record externally calculated salary values and approve exports to accounting.',
  system:'Technical account and audit metadata overview. No marks or payment records.'
};
const schemas:Record<string,Record<string,string[]>>={
  admissions:{intakes:['intake','program','department','seats','minimumMerit','open'],applications:['name','email','department','intake','merit','category','status','remarks','documentReference']},
  library:{books:['title','isbn','author','category','copies','available','resourceUrl'],loans:['book','student','status','dueDate','returnDate','fine','feeId']},
  hostel:{rooms:['hostel','room','capacity','available','fee'],allocations:['student','room','startDate','active','feeId'],requests:['student','category','reason','from','to','status','remarks']},
  transport:{routes:['name','vehicle','driver','stops','fee','locationAt','alert'],allocations:['student','route','stop','active','feeId']},
  events:{events:['title','category','venue','startsAt','endsAt','capacity','registered','myRegistration','description']},
  grievances:{grievances:['category','description','status','confidential','assigned','dueAt','escalated','response']},
  alumni:{profiles:['name','department','graduationYear','company','role','mentoring','verified'],mentoring:['alumni','student','message','status','response'],referrals:['title','company','details','url','published']},
  recruitment:{companies:['name','industry','website','status','description'],jobs:['company','title','location','packageLpa','minCgpa','deadline','status'],applications:['student','company','title','department','cgpa','status','consent','remarks']},
  'coding-challenges':{problems:['title','topic','difficulty','statement','hints','published','opensAt','closesAt','solved'],cases:['problemId','input','expected','sample'],submissions:['problem','student','language','verdict','passed','total','createdAt']},
  learning:{courses:['title','department','description','published','enrolled','learners','completedLessons','lessons'],assessments:['title','durationMinutes','passPercentage','published'],results:['title','student','status','score','total','flags','submittedAt'],questions:['prompt','type','marks','optionA','optionB','optionC','optionD','correctAnswer'],flags:['attemptId','reason','time']},
  'exam-office':{exams:['title','type','subject','department','semester','section','startsAt','endsAt','room'],seats:['student','exam','building','floor','room','seat','instructions','hallTicketEligible'],results:['student','subject','session','total','publishedAt'],revaluations:['student','status','reason','remarks','paymentStatus']},
  documents:{requests:['student','type','status'],certificates:['student','name','category','issuedAt','revoked']},
  finance:{fees:['student','category','amount','dueDate','status','receipt']},
  leave:{leaves:['staff','category','from','to','reason','status','remarks']},
  'master-data':{students:['roll','name','department','program','year','semester','section'],promotions:['student','academicYear','decision','fromSemester','toSemester','reviewReference']},
  'project-progress':{projects:['title','domain','department','guide','status','github','demo'],milestones:['project','title','description','dueDate','status','evidence','remarks'],updates:['project','progress','updateText','createdAt'],showcase:['project','category']},
  accreditation:{outcomes:['subject','code','programOutcome','description','threshold','attainment','evidenceCount','met']},
  insights:{students:['student','department','attendance','cgpa','failedResults','needsSupport','advisory'],departments:['department','students','needsSupport']},
  payroll:{entries:['staff','month','gross','deductions','net','status','reference']},
  system:{roleCounts:['role','count'],audit:['createdAt','action']}
};

function actionsFor(module:string,role:string,d:Row):Action[]{
  const a=(key:string,label:string,fields:Field[],description?:string):Action=>({key,label,fields,description});
  const rows=(key:string)=>d[key]||[];
  const pick=(key:string,name:string,label:string,fn:(r:Row)=>string,predicate:(r:Row)=>boolean=()=>true)=>options(name,label,rows(key).filter(predicate),fn);
  const student=()=>pick('students','studentId','Student',r=>r.roll+' · '+r.name);
  const is=(...roles:string[])=>roles.includes(role);
  const result:Action[]=[];
  switch(module){
  case 'admissions':
    if(is('ROLE_ADMISSIONS','ROLE_ADMIN')){
      result.push(a('intake','Open intake',[text('intake','Intake year / name'),text('department','Department'),text('program','Program'),input('seats','Seats','number',false,1,5000),input('minimumMerit','Minimum merit (%)','number',false,0,100)]),
        a('verify','Verify application',[pick('applications','id','Application',r=>r.name+' · '+r.department,r=>r.status==='SUBMITTED'),input('merit','Verified merit (%)','number',false,0,100),input('remarks','Verification remarks','textarea')]),
        a('reject','Reject application',[pick('applications','id','Application',r=>r.name,r=>['SUBMITTED','VERIFIED','OFFERED'].includes(r.status)),input('remarks','Reason','textarea')]),
        a('close-intake','Close intake',[pick('intakes','id','Intake',r=>r.intake+' · '+r.department,r=>r.open)]),
        a('offer-next','Offer next merit seat',[pick('intakes','id','Closed intake',r=>r.intake+' · '+r.department,r=>!r.open)],'Ranks verified merit, then application date. Reservation quotas require college policy configuration.'));
      if(is('ROLE_ADMIN'))result.push(a('matriculate','Confirm admission',[pick('applications','id','Offered application',r=>r.name,r=>r.status==='OFFERED'),text('rollNo','Roll number'),text('regNo','Registration number'),input('collegeEmail','College email','email'),input('password','Temporary password (12+ characters)','password'),text('section','Section'),text('receiptReference','Official receipt reference'),flag('verifiedPayment','I verified the college fee receipt')],'Creates a student and login; the college must verify payment separately.'));
    }break;
  case 'library':
    if(is('ROLE_LIBRARIAN'))result.push(a('add-book','Catalogue a book',[text('title','Title'),text('isbn','ISBN / accession reference'),text('author','Author'),text('category','Category'),input('copies','Copies','number',false,1,10000),input('resourceUrl','Digital resource link','url',true)]),
      a('issue','Issue book',[student(),pick('books','bookId','Book',r=>r.title+' · '+r.available+' available')]),
      a('return','Return book',[pick('loans','id','Active loan',r=>r.student+' · '+r.book,r=>r.status==='ISSUED')]),
      a('renew','Renew loan',[pick('loans','id','Active loan',r=>r.student+' · '+r.book,r=>r.status==='ISSUED')]));
    if(is('ROLE_STUDENT'))result.push(a('reserve','Reserve book',[pick('books','bookId','Catalogue book',r=>r.title+' · '+r.author)]));break;
  case 'hostel':
    if(is('ROLE_WARDEN'))result.push(a('add-room','Add room',[text('hostel','Hostel'),text('room','Room'),input('capacity','Capacity','number',false,1,20),input('fee','Fee (INR)','number',false,0)]),
      a('allocate','Allocate room',[student(),pick('rooms','roomId','Room',r=>r.hostel+' · '+r.room+' · '+r.available+' beds',r=>r.available>0)]),
      a('release','Release room',[pick('allocations','id','Allocation',r=>r.student+' · '+r.room,r=>r.active)]),
      a('resolve','Review request',[pick('requests','id','Pending request',r=>r.student+' · '+r.category,r=>r.status==='PENDING'),choice('status','Decision',['APPROVED','REJECTED']),input('remarks','Remarks','textarea')]));
    if(is('ROLE_STUDENT'))result.push(a('request','Hostel request',[choice('category','Request type',['OUT_PASS','ROOM_CHANGE','MAINTENANCE']),input('reason','Reason','textarea'),input('fromDate','From (required for out-pass)','date',true),input('toDate','To (required for out-pass)','date',true)]));break;
  case 'transport':
    if(is('ROLE_TRANSPORT'))result.push(a('add-route','Create route',[text('name','Route'),text('vehicle','Vehicle registration'),text('driver','Driver'),input('stops','Stops (comma separated)','textarea'),input('fee','Fee (INR)','number',false,0)]),
      a('allocate','Assign route',[student(),pick('routes','routeId','Route',r=>r.name),text('stop','Stop (matching route list)')]),
      a('release','Release allocation',[pick('allocations','id','Allocation',r=>r.student+' · '+r.route,r=>r.active)]),
      a('location','Report vehicle position',[pick('routes','id','Route',r=>r.name),input('latitude','Latitude','number',false,-90,90),input('longitude','Longitude','number',false,-180,180)],'Use coordinates from the vehicle device. Locations are shown only to allocated users.'),
      a('alert','Send route alert',[pick('routes','id','Route',r=>r.name),input('alert','Delay or breakdown update','textarea')]));
    break;
  case 'events':
    if(is('ROLE_ADMIN','ROLE_PRINCIPAL','ROLE_HOD'))result.push(a('create','Publish event',[text('title','Title'),text('category','Category'),text('venue','Venue'),input('description','Description','textarea'),input('startsAt','Starts','datetime-local'),input('endsAt','Ends','datetime-local'),input('capacity','Capacity','number',false,1),text('department','Department (optional)',true)]));
    if(is('ROLE_STUDENT','ROLE_FACULTY','ROLE_ALUMNI','ROLE_INSTRUCTOR'))result.push(a('register','Register for event',[pick('events','id','Event',r=>r.title,r=>!r.myRegistration)]),a('cancel','Cancel registration',[pick('events','id','Event',r=>r.title,r=>r.myRegistration)]));break;
  case 'grievances':
    if(is('ROLE_STUDENT','ROLE_PARENT'))result.push(a('submit','Submit grievance',[choice('category','Category',['ACADEMIC','ANTI_RAGGING','FEES','CAMPUS','OTHER']),input('description','Describe the issue','textarea'),flag('confidential','Confidential (Principal only)')]));
    else result.push(a('resolve','Review grievance',[pick('grievances','id','Case',r=>r.category+' · '+r.status+' · '+r.id.slice(0,8),r=>r.status!=='CLOSED'),choice('status','Status',['IN_REVIEW','CLOSED']),input('response','Response','textarea')]));break;
  case 'alumni':
    if(is('ROLE_ALUMNI'))result.push(a('profile','Save alumni profile',[text('name','Name'),text('department','Department'),input('graduationYear','Graduation year','number',false,1900),text('company','Company'),text('role','Role'),flag('mentoring','Available to mentor')]),a('respond','Respond to mentorship',[pick('mentoring','id','Request',r=>r.student+' · '+r.message,r=>r.status==='REQUESTED'),choice('status','Decision',['ACCEPTED','DECLINED']),input('response','Response','textarea')]),a('referral','Submit career referral',[text('title','Role title'),text('company','Company'),input('url','HTTPS job link','url'),input('details','Details','textarea')]));
    if(is('ROLE_STUDENT'))result.push(a('mentor','Request mentoring',[pick('profiles','id','Alumni',r=>r.name+' · '+r.company,r=>r.verified&&r.mentoring),input('message','Message','textarea')]));
    if(is('ROLE_ADMIN'))result.push(a('verify','Verify alumnus',[pick('profiles','id','Profile',r=>r.name,r=>!r.verified)]),a('publish-referral','Publish referral',[pick('referrals','id','Referral',r=>r.title,r=>!r.published)]));break;
  case 'recruitment':
    if(is('ROLE_RECRUITER'))result.push(a('company','Submit company profile',[text('name','Company'),text('industry','Industry'),input('website','Website','url'),input('description','Description','textarea')]),a('job','Submit job opening',[text('title','Role'),text('location','Location'),text('packageLpa','Package (LPA)'),text('branches','Eligible branches (or ALL)'),input('minCgpa','Minimum CGPA','number',false,0,10),input('deadline','Deadline','date'),input('description','Job details','textarea')]),
      a('review-application','Review candidate',[pick('applications','id','Consenting candidate',r=>r.student+' · '+r.status),choice('status','Next stage',['SHORTLISTED','INTERVIEW_SCHEDULED','OFFERED','REJECTED']),input('remarks','Remarks / schedule','textarea')]));
    if(is('ROLE_PLACEMENT'))result.push(a('approve-company','Approve company',[pick('companies','id','Company',r=>r.name,r=>r.status==='PENDING')]),a('approve-job','Approve and publish job',[pick('jobs','id','Job',r=>r.title+' · '+r.company,r=>r.status==='PENDING')]));
    if(is('ROLE_STUDENT'))result.push(a('consent','Manage recruiter consent',[pick('applications','id','Application',r=>r.company+' · '+r.title),flag('consent','Allow recruiter to see my placement profile')],'Only your applied company may see your name, department, CGPA and application status. Uncheck to withdraw.'));break;
  case 'coding-challenges':
    if(is('ROLE_FACULTY','ROLE_INSTRUCTOR'))result.push(a('problem','Create challenge',[text('title','Title'),text('topic','Topic'),choice('difficulty','Difficulty',['EASY','MEDIUM','HARD']),input('statement','Problem statement','textarea'),input('hints','Hints','textarea',true),input('opensAt','Opens (optional)','datetime-local',true),input('closesAt','Closes (optional)','datetime-local',true)]),a('test-case','Add test case',[pick('problems','id','Draft challenge',r=>r.title,r=>!r.published),input('input','Standard input','textarea',true),input('expected','Expected output','textarea',true),flag('sample','Public sample (unchecked = hidden)')]),a('publish','Publish challenge',[pick('problems','id','Draft challenge',r=>r.title,r=>!r.published)]));
    if(is('ROLE_STUDENT')&&d.judgeConfigured)result.push(a('submit','Submit code',[pick('problems','id','Challenge',r=>r.title),choice('language','Language',d.languages||[]),input('source','Source code','textarea')],'The isolated judge evaluates hidden and public tests. Source code is never executed on the web server.'));
    break;
  case 'master-data':
    result.push(a('promotion','Record promotion decision',[pick('students','studentId','Student',r=>r.roll+' · semester '+r.semester),text('academicYear','Academic year'),choice('decision','Decision',['PROMOTE','HOLD']),text('reviewReference','Official review reference'),flag('confirm','I reviewed the official university decision')],'This records a reviewed promotion or hold; it is not an automatic university-credit evaluation.'));
    break;
  case 'project-progress':
    if(is('ROLE_STUDENT'))result.push(a('milestone','Create milestone',[pick('projects','projectId','My active project',r=>r.title,r=>r.own&&r.status==='IN_PROGRESS'),text('title','Milestone'),input('description','Description','textarea'),input('dueDate','Due date','date')]),a('update','Post progress',[pick('projects','projectId','My active project',r=>r.title,r=>r.own&&r.status==='IN_PROGRESS'),input('progress','Progress (%)','number',false,0,100),input('updateText','Weekly update','textarea')]),a('submit-milestone','Submit milestone',[pick('milestones','id','Milestone',r=>r.title,r=>['OPEN','RETURNED'].includes(r.status)),input('evidence','Evidence reference / notes','textarea')]));
    if(is('ROLE_FACULTY'))result.push(a('review-milestone','Review milestone',[pick('milestones','id','Submitted milestone',r=>r.title,r=>r.status==='SUBMITTED'),choice('status','Decision',['APPROVED','RETURNED']),input('remarks','Remarks','textarea')]));
    if(is('ROLE_ADMIN','ROLE_HOD'))result.push(a('showcase','Showcase approved project',[pick('projects','projectId','Approved project',r=>r.title,r=>r.status==='APPROVED'),choice('category','Showcase category',['BEST_PROJECT','INNOVATION','AI_ML','SOFTWARE','SUSTAINABILITY','RESEARCH','INDUSTRY','STARTUP','HACKATHON'])]));break;
  case 'accreditation':
    if(is('ROLE_FACULTY','ROLE_HOD','ROLE_ADMIN'))result.push(a('outcome','Define course outcome',[pick('subjects','subjectId','Subject',r=>r.code+' · '+r.name),text('code','CO code'),text('programOutcome','Mapped PO code'),input('description','Outcome description','textarea'),input('threshold','Target attainment (%)','number',false,0,100)]),a('evidence','Record assessment outcome evidence',[pick('outcomes','outcomeId','Outcome',r=>r.subject+' · '+r.code),student(),text('assessmentRef','Assessment / question reference'),input('earned','Marks earned','number',false,0),input('possible','Possible marks','number',false,0.01)]));break;
  case 'payroll':
    if(is('ROLE_ADMIN'))result.push(a('entry','Record payroll data',[pick('staff','staffId','Staff account',r=>r.username),text('month','Month (YYYY-MM)'),input('gross','Gross salary (INR)','number',false,0),input('deductions','Deductions (INR)','number',false,0),text('reference','External accounting reference')]));
    if(is('ROLE_PRINCIPAL'))result.push(a('approve','Approve payroll entry',[pick('entries','id','Draft entry',r=>r.staff+' · '+r.month,r=>r.status==='DRAFT')]));break;
  case 'learning':
    if(is('ROLE_FACULTY','ROLE_INSTRUCTOR'))result.push(a('course','Create course',[text('title','Title'),input('description','Description','textarea'),text('department','Department (optional)',true)]),a('lesson','Add lesson',[pick('courses','courseId','Course',r=>r.title),text('title','Lesson title'),input('content','Lesson text','textarea'),input('resourceUrl','HTTPS resource','url',true),input('position','Order','number',false,1)]),a('publish-course','Publish course',[pick('courses','id','Draft course',r=>r.title,r=>!r.published)]),
      a('assessment','Create assessment',[pick('courses','courseId','Course',r=>r.title),text('title','Title'),input('durationMinutes','Duration (minutes)','number',false,1,180),input('passPercentage','Pass percentage','number',false,0,100),input('maxFlags','Maximum integrity flags','number',false,1,100)]),
      a('question','Add question',[pick('assessments','assessmentId','Draft assessment',r=>r.title,r=>!r.published),choice('type','Question type',['MCQ','TRUE_FALSE','SHORT']),input('prompt','Question','textarea'),text('optionA','Option A (MCQ)',true),text('optionB','Option B (MCQ)',true),text('optionC','Option C (MCQ)',true),text('optionD','Option D (MCQ)',true),text('correctAnswer','Correct answer: A/B/C/D, TRUE/FALSE, or short text'),input('marks','Marks','number',false,1,1000)]),a('publish-assessment','Publish assessment',[pick('assessments','id','Draft assessment',r=>r.title,r=>!r.published)]));
    if(is('ROLE_STUDENT'))result.push(a('enroll','Enroll in course',[pick('courses','id','Course',r=>r.title,r=>!r.enrolled)]));break;
  case 'exam-office':
    if(is('ROLE_EXAMINATION'))result.push(a('schedule','Schedule examination',[pick('subjects','subjectId','Subject',r=>r.code+' · '+r.name),text('title','Exam name'),choice('type','Type',['INTERNAL','SEMESTER','PRACTICAL']),text('room','Room'),text('section','Section (optional)',true),input('startsAt','Starts','datetime-local'),input('endsAt','Ends','datetime-local')]),a('seat','Allocate examination seat',[pick('exams','examId','Exam',r=>r.title+' · '+r.subject),student(),text('building','Building'),text('floor','Floor'),text('room','Room'),text('seat','Seat number'),input('instructions','Instructions','textarea',true)]),a('review-revaluation','Review revaluation',[pick('revaluations','id','Request',r=>r.student+' · '+r.status,r=>['REQUESTED','IN_REVIEW'].includes(r.status)),choice('status','Decision',['IN_REVIEW','COMPLETED','REJECTED']),input('remarks','Remarks','textarea')]));
    if(is('ROLE_STUDENT'))result.push(a('revaluation','Request revaluation',[pick('results','resultId','Published result',r=>r.subject+' · '+r.session,r=>!!r.publishedAt),input('reason','Reason','textarea')],'Only semester results published within the previous seven days are eligible.'));break;
  case 'documents':
    if(is('ROLE_ADMIN'))result.push(a('issue','Issue approved document',[pick('requests','requestId','Resolved request',r=>r.student+' · '+r.type)]),a('revoke','Revoke document',[pick('certificates','id','Certificate',r=>r.student+' · '+r.category,r=>!r.revoked)]));break;
  case 'finance':
    if(is('ROLE_ADMIN'))result.push(a('charge','Assign fee',[student(),text('category','Fee category'),input('amount','Amount in INR','number',false,0.01),input('dueDate','Due date','date')]));break;
  case 'leave':
    if(is('ROLE_FACULTY','ROLE_INSTRUCTOR','ROLE_COORDINATOR','ROLE_HOD'))result.push(a('apply','Apply for leave',[choice('category','Leave type',['CASUAL','MEDICAL','DUTY','OTHER']),input('fromDate','From','date'),input('toDate','To','date'),input('reason','Reason','textarea')]));
    if(is('ROLE_HOD','ROLE_PRINCIPAL'))result.push(a('review','Review leave',[pick('leaves','id','Pending leave',r=>r.staff+' · '+r.from,r=>r.status===(role==='ROLE_HOD'?'PENDING_HOD':'PENDING_PRINCIPAL')),choice('status','Decision',['APPROVED','REJECTED']),input('remarks','Remarks','textarea')]));break;
  }
  return result;
}

export function WorkflowForm({fields,onSubmit,label,description}:{fields:Field[];onSubmit:(d:Row)=>Promise<void>;label:string;description?:string}){
  const [values,setValues]=useState<Row>({}),[busy,setBusy]=useState(false),[message,setMessage]=useState(''),[error,setError]=useState(false);
  async function submit(e:React.FormEvent){e.preventDefault();if(busy)return;setBusy(true);setMessage('');try{
    const payload=Object.fromEntries(fields.filter(f=>f.type==='checkbox'||values[f.name]!==undefined&&values[f.name]!=='').map(f=>[f.name,f.type==='number'?Number(values[f.name]):f.type==='checkbox'?!!values[f.name]:values[f.name]]));
    await onSubmit(payload);setValues({});setMessage('Saved successfully.');setError(false);
  }catch(e){setError(true);setMessage(errorText(e));}finally{setBusy(false)}}
  return <form onSubmit={submit} className="cw-form">{description&&<p className="cw-muted">{description}</p>}<div className="cw-fields">{fields.map(f=><label key={f.name} className={f.type==='textarea'||f.type==='checkbox'?'cw-wide':''}>{f.type==='checkbox'?<span className="cw-check"><input type="checkbox" checked={!!values[f.name]} onChange={e=>setValues(v=>({...v,[f.name]:e.target.checked}))}/>{f.label}</span>:<><span>{f.label}{!f.optional&&<b> *</b>}</span>{f.options?<select required={!f.optional} value={values[f.name]||''} onChange={e=>setValues(v=>({...v,[f.name]:e.target.value}))}><option value="">Select {f.label.toLowerCase()}</option>{f.options.map(o=><option key={o.value} value={o.value}>{o.label}</option>)}</select>:f.type==='textarea'?<textarea required={!f.optional} maxLength={f.name==='csv'?100000:f.name==='source'?20000:12000} rows={4} value={values[f.name]||''} onChange={e=>setValues(v=>({...v,[f.name]:e.target.value}))}/>:<input type={f.type||'text'} required={!f.optional} min={f.min} max={f.max} maxLength={600} step={f.type==='number'?'any':undefined} value={values[f.name]||''} onChange={e=>setValues(v=>({...v,[f.name]:e.target.value}))} placeholder={f.placeholder}/>}</>}</label>)}</div>{message&&<p role="status" className={error?'cw-error':'cw-success'}>{error?<AlertCircle size={16}/>:<CheckCircle2 size={16}/>} {message}</p>}<button className="cc-primary" disabled={busy||fields.some(f=>!f.optional&&f.options?.length===0)}>{busy?'Saving…':label}<ArrowRight size={16}/></button></form>
}

function DataTable({name,rows,columns,extra}:{name:string;rows:Row[];columns:string[];extra?:(row:Row)=>React.ReactNode}){
  const [query,setQuery]=useState('');
  const visible=rows.filter(r=>columns.some(c=>display(r[c]).toLowerCase().includes(query.toLowerCase())));
  return <section className="cw-panel"><header className="cw-panel-head"><div><h2>{headings(name)}</h2><span>{rows.length} {rows.length===1?'record':'records'}</span></div><label className="cw-search"><Search size={16}/><input aria-label={'Search '+name} placeholder="Search records" value={query} onChange={e=>setQuery(e.target.value)}/></label></header>
    <div className="cw-table-scroll"><table><thead><tr>{columns.map(c=><th key={c}>{headings(c)}</th>)}{extra&&<th>Action</th>}</tr></thead><tbody>{visible.map((r,i)=><tr key={r.id||i}>{columns.map(c=><td key={c}>{['status','published','verified','active','hallTicketEligible'].includes(c)?<span className={'cw-chip '+(r[c]===true||['APPROVED','ADMITTED','ISSUED','PUBLISHED','COMPLETED','CLOSED','PAID','RETURNED','VERIFIED'].includes(r[c])?'good':'neutral')}>{display(r[c])}</span>:['url','website','resourceUrl','github','demo'].includes(c)&&typeof r[c]==='string'&&r[c].startsWith('https://')?<a className="cw-link" href={r[c]} target="_blank" rel="noreferrer">Open <ExternalLink size={13}/></a>:display(r[c])}</td>)}{extra&&<td>{extra(r)}</td>}</tr>)}</tbody></table>{visible.length===0&&<div className="cw-empty"><ClipboardList size={28}/><strong>{query?'No matching records':'No records yet'}</strong><span>{query?'Try another search.':'New records appear here when saved.'}</span></div>}</div></section>
}
function csvDownload(name:string,rows:Row[],keys:string[]){
  const quote=(x:unknown)=>{let s=display(x);if(/^[=+\-@\t\r]/.test(s))s="'"+s;return '"'+s.replace(/"/g,'""')+'"'};
  const url=URL.createObjectURL(new Blob([[keys.map(quote).join(','),...rows.map(r=>keys.map(k=>quote(r[k])).join(','))].join('\n')],{type:'text/csv;charset=utf-8'}));
  const a=document.createElement('a');a.href=url;a.download=name+'.csv';a.click();URL.revokeObjectURL(url);
}
function Certificate({row}:{row:Row}){
  const [qr,setQr]=useState('');const link=window.location.origin+'/verify-document/NEC/'+row.verificationCode;
  useEffect(()=>{QRCode.toDataURL(link,{width:160,margin:1}).then(setQr).catch(()=>setQr(''))},[link]);
  return <div className="cw-certificate"><strong>{row.category?.replace(/_/g,' ')}</strong><p>{row.name} · {row.student}</p><span>Issued {String(row.issuedAt||'').slice(0,10)}</span>{qr&&<img src={qr} alt="Document verification QR"/>}<a href={link} target="_blank" rel="noreferrer">Verify validity</a><small>{row.revoked?'Revoked':'Official record; print from browser'}</small><button type="button" onClick={()=>window.print()} className="cw-secondary"><Download size={15}/> Print</button></div>
}
function AssessmentPlayer({assessment,onClose}:{assessment:Row;onClose:()=>void}){
  const [attempt,setAttempt]=useState<Row|null>(null),[answers,setAnswers]=useState<Record<string,string>>({}),[index,setIndex]=useState(0),[error,setError]=useState(''),[busy,setBusy]=useState(false),[seconds,setSeconds]=useState(0);
  const current=useRef<Row|null>(null),latest=useRef<Record<string,string>>({}),saved=useRef<Record<string,string>>({}),saving=useRef(false),submitted=useRef(false);
  const change=useCallback((id:string,value:string)=>{latest.current={...latest.current,[id]:value};setAnswers(latest.current)},[]);
  const update=useCallback((a:Row)=>{current.current=a;setAttempt(a);setSeconds(Math.max(0,Math.ceil((Date.parse(a.expiresAt)-Date.now())/1000)))},[]);
  useEffect(()=>{let active=true;apiClient.startAssessment(assessment.id).then(a=>{if(!active)return;const values=Object.fromEntries((a.questions||[]).map((q:Row)=>[q.id,q.answer||'']));latest.current=values;saved.current={...values};setAnswers(values);update(a)}).catch(e=>active&&setError(errorText(e)));return()=>{active=false}},[assessment.id,update]);
  const flush=useCallback(async()=>{const a=current.current;if(!a||a.status!=='IN_PROGRESS'||saving.current)return;saving.current=true;try{for(const [questionId,answer] of Object.entries(latest.current)){if(saved.current[questionId]===answer)continue;const next=await apiClient.attemptAction(a.id,'save',{questionId,answer});saved.current[questionId]=answer;update(next);if(next.status!=='IN_PROGRESS')break}setError('')}catch(e){setError(errorText(e)+' Answers are not confirmed saved.')}finally{saving.current=false}},[update]);
  useEffect(()=>{if(attempt?.status!=='IN_PROGRESS')return;const timer=setInterval(()=>setSeconds(Math.max(0,Math.ceil((Date.parse(current.current?.expiresAt)-Date.now())/1000))),1000);const autosave=setInterval(()=>void flush(),30000);
    const visibility=()=>{if(document.visibilityState==='hidden'&&current.current?.status==='IN_PROGRESS'){void apiClient.attemptAction(current.current.id,'flag',{reason:'TAB_HIDDEN'}).then(update).catch(e=>setError(errorText(e)))}};document.addEventListener('visibilitychange',visibility);return()=>{clearInterval(timer);clearInterval(autosave);document.removeEventListener('visibilitychange',visibility)}},[attempt?.status,flush,update]);
  useEffect(()=>{if(attempt?.status==='IN_PROGRESS'&&seconds===0&&!submitted.current){submitted.current=true;void apiClient.attemptAction(attempt.id,'resume').then(update).catch(e=>{submitted.current=false;setError(errorText(e))})}},[attempt?.status,seconds,attempt?.id,update]);
  async function submit(){if(!current.current||saving.current||busy)return;if(!window.confirm('Submit this assessment? You cannot change answers after submission.'))return;setBusy(true);try{await flush();if(Object.entries(latest.current).some(([id,value])=>saved.current[id]!==value)&&current.current.status==='IN_PROGRESS')throw new Error('Some answers were not saved. Retry before submitting.');update(await apiClient.attemptAction(current.current.id,'submit'));}catch(e){setError(errorText(e))}finally{setBusy(false)}}
  if(!attempt)return <div className="cw-panel"><h2>{assessment.title}</h2><p role="status">{error||'Starting assessment…'}</p><button className="cw-secondary" onClick={onClose}>Back</button></div>;
  if(attempt.status==='SUBMITTED')return <section className="cw-panel cw-result"><CheckCircle2 size={48}/><h2>Assessment submitted</h2><strong>{attempt.score} / {attempt.total}</strong><span className="cw-chip good">{attempt.passed?'Passed':'Completed'}</span><p>Integrity flags: {attempt.flags}</p><button className="cc-primary" onClick={onClose}>Return to learning</button></section>;
  const q=attempt.questions?.[Math.min(index,attempt.questions.length-1)];
  return <section className="cw-panel cw-assessment"><header className="cw-panel-head"><div><h2>{attempt.title}</h2><span>Tab switching is flagged. Answers are saved every 30 seconds.</span></div><strong className="cw-clock"><Clock3 size={19}/>{Math.floor(seconds/60)}:{String(seconds%60).padStart(2,'0')}</strong></header>{error&&<p className="cw-error" role="alert">{error}</p>}
    <div className="cw-question-palette">{attempt.questions.map((item:Row,i:number)=><button key={item.id} onClick={()=>{void flush();setIndex(i)}} className={(i===index?'active ':'')+(answers[item.id]?'answered':'')}>{i+1}</button>)}</div>
    {q&&<div className="cw-question"><span>Question {index+1} · {q.marks} marks</span><h3>{q.prompt}</h3>{q.options?.length?q.options.map((opt:Row)=><label key={opt.id} className={answers[q.id]===opt.id?'selected':''}><input type="radio" name={q.id} checked={answers[q.id]===opt.id} onChange={()=>change(q.id,opt.id)}/>{opt.text}</label>):<textarea rows={6} value={answers[q.id]||''} maxLength={2000} onChange={e=>change(q.id,e.target.value)} placeholder="Enter your answer"/>}</div>}
    <div className="cw-assessment-actions"><button className="cw-secondary" disabled={index===0} onClick={()=>{void flush();setIndex(i=>i-1)}}><ArrowLeft size={16}/> Previous</button><button className="cw-secondary" onClick={()=>void flush()}>Save answers</button><button className="cw-secondary" disabled={index>=attempt.questions.length-1} onClick={()=>{void flush();setIndex(i=>i+1)}}>Next <ArrowRight size={16}/></button><button className="cc-primary" disabled={busy||seconds===0} onClick={submit}>{busy?'Submitting…':'Submit assessment'}</button></div>
    <p className="cw-muted">You can resume an in-progress attempt before the timer expires. Integrity monitoring is advisory; browser flags alone do not establish misconduct.</p>
  </section>
}

export function CampusWorkspace(){
  const {module=''}=useParams();const {user}=useAuth();const role=user?.role||'';const def=campusDefinitions.find(d=>d.key===module&&d.roles.includes(role));
  const [importResult,setImportResult]=useState<Row|null>(null);
  const [data,setData]=useState<Row|null>(null),[loading,setLoading]=useState(true),[error,setError]=useState(''),[actionKey,setActionKey]=useState(''),[assessment,setAssessment]=useState<Row|null>(null),[notice,setNotice]=useState('');
  const load=useCallback(async()=>{setLoading(true);setError('');try{setData(await apiClient.campusOverview(module))}catch(e){setError(errorText(e))}finally{setLoading(false)}},[module]);
  useEffect(()=>{setData(null);setImportResult(null);setActionKey('');setAssessment(null);setNotice('');if(def)void load()},[module,role,load,!!def]);
  if(!def)return <section className="cw-panel"><h2>Workspace unavailable</h2><p>This module is not enabled for your role.</p><Link to={homeForRole(role)}>Return to dashboard</Link></section>;
  const Icon=def.icon,actions=data?actionsFor(module,role,data):[],active=actions.find(a=>a.key===actionKey)||actions[0];
  const execute=async(key:string,d:Row)=>{await apiClient.campusAction(module,key,d);setNotice('Changes saved.');await load()};
  const quick=async(key:string,d:Row)=>{setNotice('');try{await execute(key,d)}catch(e){setNotice(errorText(e))}};
  const tableSpec=schemas[module]||{};
  return <div className="cw-workspace">
    <header className="cw-hero"><div className="cw-hero-copy"><div className="cw-hero-icon"><Icon size={26}/></div><div><span className="cw-eyebrow">CampusConnect workspace</span><h1>{def.title}</h1><p>{descriptions[module]}</p></div></div><button className="cw-refresh" onClick={load} disabled={loading}><RefreshCw size={17}/> Refresh</button></header>
    {error&&<section className="cw-panel cw-error" role="alert"><AlertCircle size={20}/>{error}<button className="cw-secondary" onClick={load}>Retry</button></section>}
    {loading&&!data&&<div className="cw-panel cw-empty"><RefreshCw size={24}/><span>Loading verified records…</span></div>}
    {data&&assessment?<AssessmentPlayer assessment={assessment} onClose={()=>{setAssessment(null);void load()}}/>:data&&<>
      <div className="cw-metrics">{Object.entries(data.metrics||Object.fromEntries(Object.keys(tableSpec).slice(0,4).map(k=>[k,(data[k]||[]).length]))).map(([name,value])=><article key={name}><span>{headings(name)}</span><strong>{display(value)}</strong><small>{name==='paid'||name==='due'?'INR':'Total in your scope'}</small></article>)}</div>
      {module==='coding-challenges'&&!data.judgeConfigured&&<p className="cw-muted">The isolated Judge0 service is not configured. Problem browsing and authoring are available; submissions are disabled until the administrator connects the judge.</p>}{notice&&<p role="status" className={notice==='Changes saved.'?'cw-success':'cw-error'}>{notice}</p>}
      {module==='master-data'&&<section className="cw-panel"><h2>Student CSV import</h2><p className="cw-muted">Header: rollNo,regNo,firstName,lastName,email,department,program,year,semester,section. Use unquoted comma-separated rows (up to 500); validate before importing. Credentials are displayed once after import.</p><WorkflowForm key="import-preview" fields={[input('csv','CSV contents','textarea')]} label="Validate CSV" onSubmit={async d=>{setImportResult(await apiClient.campusAction(module,'import-preview',d));}}/><WorkflowForm key="import-commit" fields={[input('csv','CSV contents to import','textarea'),flag('confirm','Import valid rows and generate temporary credentials')]} label="Import valid rows" onSubmit={async d=>{if(!d.confirm)throw new Error('Confirm import first.');setImportResult(await apiClient.campusAction(module,'import-commit',d));await load()}}/>{importResult&&<><DataTable name="valid" rows={importResult.valid||[]} columns={['row','roll','email','department']}/><DataTable name="errors" rows={importResult.errors||[]} columns={['row','message']}/>{importResult.created?.length>0&&<><p className="cw-error">Private temporary credentials — deliver individually through a secure channel. They are not stored in plaintext.</p><DataTable name="generated credentials" rows={importResult.created} columns={['roll','temporaryPassword']}/></>}</>}</section>}
      {actions.length>0&&<section className="cw-panel cw-actions"><header className="cw-panel-head"><div><h2><Plus size={19}/> Manage workflow</h2><span>Changes are validated by the server and saved to the college database.</span></div></header><div className="cw-action-tabs" role="group" aria-label="Select action">{actions.map(a=><button key={a.key} type="button" className={active?.key===a.key?'active':''} onClick={()=>setActionKey(a.key)}>{a.label}</button>)}</div>{active&&<WorkflowForm key={active.key} fields={active.fields} label={active.label} description={active.description} onSubmit={d=>execute(active.key,d)}/>}</section>}
      {module==='learning'&&role==='ROLE_STUDENT'&&<section className="cw-panel"><header className="cw-panel-head"><div><h2>My lessons</h2><span>Enrolled courses and lesson completion</span></div></header><div className="cw-lesson-grid">{(data.lessons||[]).map((l:Row)=><article key={l.id}><span>{l.course} · Lesson {l.position}</span><h3>{l.title}</h3><p>{l.content}</p>{l.resourceUrl&&<a className="cw-link" href={l.resourceUrl} target="_blank" rel="noreferrer">Open resource <ExternalLink size={15}/></a>}<button disabled={l.completed} className="cw-secondary" onClick={()=>quick('complete',{id:l.id})}>{l.completed?<><CheckCircle2 size={16}/> Completed</>:'Mark completed'}</button></article>)}</div>{!data.lessons?.length&&<div className="cw-empty">Enroll in a published course to access lessons.</div>}</section>}
      {module==='learning'&&role!=='ROLE_STUDENT'&&<DataTable name="lessons" rows={data.lessons||[]} columns={['course','title','position','resourceUrl']}/>}
      {module==='transport'&&<div className="cw-location-grid">{(data.routes||[]).filter((r:Row)=>r.latitude!=null&&r.longitude!=null).map((r:Row)=><article className="cw-panel" key={r.id}><h3>{r.name}</h3><p className="cw-muted">Last reported {new Date(r.locationAt).toLocaleString()}</p><strong>{Number(r.latitude).toFixed(5)}, {Number(r.longitude).toFixed(5)}</strong><a className="cc-primary" href={'https://www.google.com/maps?q='+encodeURIComponent(r.latitude+','+r.longitude)} target="_blank" rel="noreferrer">Open reported location <ExternalLink size={16}/></a><p>{r.alert}</p></article>)}</div>}
      {module==='documents'&&(data.certificates||[]).length>0&&<section className="cw-panel"><h2>Issued records</h2><div className="cw-certificate-grid">{data.certificates.map((r:Row)=><Certificate key={r.id} row={r}/>)}</div></section>}
      {Object.entries(tableSpec).map(([key,cols])=><DataTable key={key} name={key} rows={data[key]||[]} columns={cols}
        extra={module==='learning'&&key==='assessments'&&role==='ROLE_STUDENT'?r=><button onClick={()=>setAssessment(r)} className="cw-secondary">Start / resume <ArrowRight size={14}/></button>:module==='exam-office'&&key==='seats'&&['ROLE_STUDENT','ROLE_PARENT'].includes(role)?r=>r.hallTicketEligible?<button className="cw-secondary" onClick={()=>window.print()}>Print allocation</button>:<span className="cw-muted">Attendance / fee check pending</span>:undefined}/>)}
      {['ROLE_ADMIN','ROLE_ADMISSIONS','ROLE_LIBRARIAN','ROLE_WARDEN','ROLE_TRANSPORT','ROLE_EXAMINATION','ROLE_PLACEMENT','ROLE_INSTRUCTOR','ROLE_SYSTEM_ADMIN'].includes(role)&&<div className="cw-export">{Object.entries(tableSpec).filter(([key])=>(data[key]||[]).length>0).map(([key,cols])=><button key={key} className="cw-secondary" onClick={()=>csvDownload(module+'-'+key,data[key],cols)}><Download size={16}/> Export {headings(key)}</button>)}</div>}
    </>}
  </div>
}
